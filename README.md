# Googol — Sistemas Distribuídos, Meta 1

Motor de pesquisa Web em Java 25 LTS, com Spring Boot, Java RMI e Jsoup. O cliente RMI de linha de comandos cumpre o papel de cliente da Meta 1; a interface Web é uma forma adicional de demonstração.

## Requisitos e instalação

- Windows 10/11, PowerShell e **JDK 25 x64**. Não basta instalar um JRE.
- Ligação à Internet na primeira compilação, para o Maven Wrapper transferir o Maven e as dependências.
- Não é necessário instalar Maven, uma base de dados, Docker ou um IDE. Python 3 só é necessário para servir o site de teste incluído.

Abre o PowerShell na pasta `googol`. Se o JDK 25 estiver instalado pelo Eclipse Temurin no local habitual do Windows, seleciona-o nesta sessão:

```powershell
$jdk = Get-ChildItem "$env:LOCALAPPDATA\Programs\Eclipse Adoptium" -Directory -Filter 'jdk-25*' | Sort-Object Name -Descending | Select-Object -First 1
if (-not $jdk) { throw 'Instala o JDK 25 ou define JAVA_HOME para a pasta do JDK.' }
$env:JAVA_HOME = $jdk.FullName
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
javac -version
```

Confirma que ambos indicam Java 25. Se instalaste o JDK noutro local, define `JAVA_HOME` para essa pasta. A configuração acima vale para a janela atual do PowerShell.

## Compilar e testar

Na pasta do projeto:

```powershell
.\mvnw.cmd clean package
```

O comando compila para Java 25, executa os testes JUnit e cria `target/googol-0.0.1-SNAPSHOT.jar`. O primeiro `clean package` pode demorar enquanto o Maven descarrega plugins e dependências.

## Arranque local

Mantendo o JDK 25 configurado na mesma janela, executa:

```powershell
powershell -ExecutionPolicy Bypass -File .\run-local.ps1
```

O script verifica se as portas estão livres, inicia dois Barrels, uma Gateway e quatro Downloaders, espera que cada componente fique pronto e limita a memória de cada JVM. Só apresenta a mensagem de sucesso depois de confirmar o arranque. A aplicação fica em [http://localhost:8080](http://localhost:8080). Para terminar:

```powershell
powershell -ExecutionPolicy Bypass -File .\stop-local.ps1
```

Os registos ficam em `runtime/logs`; a lista dos processos desta execução fica em `runtime/processes.json`. Se uma porta estiver ocupada, o arranque pára antes de iniciar processos. Executa primeiro o script de paragem; se a porta continuar ocupada, fecha a execução anterior ou identifica o processo que a usa. O script de paragem aceita o manifesto atual e o formato de lista usado por versões anteriores.

## Utilização e exemplo de crawling

Na página inicial, escreve um URL no campo **Adicionar URL para indexação**. Os Downloaders recolhem a página, extraem título, texto e ligações, e colocam as páginas descobertas na fila. Na caixa de pesquisa, escreve os termos; são devolvidas páginas que contenham todos eles, com título, URL, citação, ligações recebidas e paginação de dez resultados. A opção **Estado do sistema** mostra as pesquisas mais comuns, os Barrels ativos, tamanhos do índice, latência e distribuição de pesquisas. A página recebe alterações por SSE, sem atualização periódica.

Para uma demonstração reproduzível, abre um segundo PowerShell na pasta do projeto e executa:

```powershell
py -3 -m http.server 8765 --directory .\examples\crawler-site
```

Mantém esse servidor aberto. Na aplicação, adiciona `http://localhost:8765/index.html`, espera alguns segundos e pesquisa `distributed systems`. O crawler deve encontrar também `second.html`. Para testar backlinks, abre a ligação recebida num resultado. Termina o servidor Python com `Ctrl+C`.

## Cliente RMI de linha de comandos

Com o sistema ativo, abre outra janela do PowerShell, configura nela o JDK 25 como acima e executa:

```powershell
powershell -ExecutionPolicy Bypass -File .\run-client.ps1
```

Comandos: `index <URL>`, `search <termos>`, `backlinks <URL>`, `stats`, `help` e `exit`. O cliente volta a procurar a Gateway e tenta novamente chamadas após falhas de transporte.

## Executar em várias máquinas

Copia o projeto e o JAR para as máquinas e inicia os papéis separadamente. Define `-Djava.rmi.server.hostname=IP_DA_MAQUINA` **antes de `-jar`**, para o RMI anunciar um endereço alcançável. Reserva as portas de registo e de objetos: Gateway `2098/2198`; Barrel 1 `2099/2199`; Barrel 2 `2100/2200`. Se a interface Web for acedida remotamente, permite também TCP `8080`.

Exemplos (substitui os IPs pelos endereços da rede local):

```powershell
java -Djava.rmi.server.hostname=192.168.1.21 -Xmx384m -jar target/googol-0.0.1-SNAPSHOT.jar --googol.role=barrel --spring.main.web-application-type=none --googol.rmi.port=2099 --googol.barrel.rmi-object-port=2199 --googol.barrel.name=barrel-1 --googol.data-dir=data/barrel-1
java -Djava.rmi.server.hostname=192.168.1.22 -Xmx384m -jar target/googol-0.0.1-SNAPSHOT.jar --googol.role=barrel --spring.main.web-application-type=none --googol.rmi.port=2100 --googol.barrel.rmi-object-port=2200 --googol.barrel.name=barrel-2 --googol.data-dir=data/barrel-2
java -Djava.rmi.server.hostname=192.168.1.20 -Xmx512m -jar target/googol-0.0.1-SNAPSHOT.jar --googol.role=gateway --googol.gateway.rmi-port=2098 --googol.gateway.rmi-object-port=2198 --googol.barrel-endpoints=192.168.1.21:2099,192.168.1.22:2100 --googol.data-dir=data/gateway --server.port=8080
java -Djava.rmi.server.hostname=192.168.1.20 -Xmx384m -jar target/googol-0.0.1-SNAPSHOT.jar --googol.role=downloader --spring.main.web-application-type=none --googol.gateway.host=192.168.1.20 --googol.gateway.rmi-port=2098 --googol.downloader.id=downloader-1
```

Repete o comando Downloader para aumentar o paralelismo. O cliente RMI usa `--googol.gateway.host=IP_DA_GATEWAY` e a porta `2098`. Cada Barrel precisa de uma pasta de dados própria. A Gateway e os Barrels devem anunciar os IPs configurados; confirma que as portas acima estão permitidas pela firewall em ambas as direções necessárias.

## Persistência e limites

Os Barrels persistem cada réplica em `data/barrel-1/index.bin` e `data/barrel-2/index.bin`. A fila e o log durável de atualizações ficam em `data/gateway/gateway-state.bin`; conserva a pasta `data` entre arranques. A Gateway atribui sequências, reenvia atualizações em falta por ordem e as pesquisas alternam entre Barrels ativos e sincronizados, recorrendo à outra réplica em caso de falha. A Gateway é uma instância única: o estado sobrevive ao reinício, mas a interface e os pedidos ficam indisponíveis enquanto ela estiver parada. O log de replicação não é compactado e cresce com o índice.
