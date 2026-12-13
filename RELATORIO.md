# Googol — Relatório técnico da Meta 1

**Unidade curricular:** Sistemas Distribuídos, PL2 — 2026/27

| Elemento | Número de estudante | Turma |
|---|---:|---|
| Roberto Silva Cabral | 2023233432 | PL2 de SD |
| Rui Miguel Mendes de Sousa | 2023233496 | PL2 de SD |

## 1. Arquitetura e organização

O Googol é um motor de pesquisa em Java 25 LTS, Spring Boot e Jsoup. A aplicação contém os quatro componentes da Meta 1: Downloaders, Index Storage Barrels, RPC/RMI Gateway e RPC/RMI Client. O cliente de linha de comandos usa RMI; a interface Web e o respetivo servidor SSE são uma interface adicional para demonstração.

**Fluxo de indexação:** Cliente → `GatewayRemote.submitUrl` → fila persistente → `leaseUrl` exclusivo → Downloader → `completeUrl` → log ordenado → `BarrelRemote.apply` em cada réplica.

**Fluxo de pesquisa:** Cliente → `GatewayRemote.search` → Barrel ativo e atualizado → resultados. A Gateway alterna o Barrel inicial em round-robin e tenta as restantes réplicas se a escolhida falhar.

`DownloaderProcess` obtém o HTML, extrai título, texto e ligações com Jsoup e envia a página concluída à Gateway. `GatewayService` mantém a fila, leases, estatísticas e log de replicação. `IndexBarrel` gere o índice e a persistência local. `PageRecord`, `SearchHit`, `WorkLease` e `UpdateEnvelope` são objetos serializáveis trocados por RMI. As interfaces `GatewayRemote` e `BarrelRemote` documentam os métodos remotos; cada componente persistente escreve o seu estado através de substituição atómica de ficheiros.

## 2. Fila, índice e pesquisa

Cada URL HTTP/HTTPS é colocado uma vez na fila. Um lease com token e expiração atribui-o a um único Downloader; se este falhar, o lease expirado regressa à fila. Falhas de descarga são repetidas com atraso exponencial. Os Downloaders são processos independentes e podem trabalhar em paralelo. As ligações descobertas são acrescentadas à fila, permitindo o crawling iterativo.

Cada Barrel mantém metadados por página e um índice invertido termo→URLs. Uma pesquisa normaliza os termos e intersecta as respetivas listas de postings, devolvendo apenas páginas que contenham todos os termos. Os resultados são ordenados pelo número de ligações conhecidas recebidas e mostram título, URL completo e citação. A interface apresenta dez resultados por página e permite consultar backlinks.

## 3. RMI, multicast fiável e recuperação

`GatewayRemote` expõe submissão de URL, obtenção/conclusão/falha de leases, pesquisa, backlinks, estatísticas e subscrição de callbacks. `BarrelRemote` expõe sequência aplicada, aplicação de atualizações, pesquisa, backlinks e estatísticas. Registos RMI e objetos remotos usam portas distintas e configuráveis: Gateway 2098/2198; Barrels 2099/2199 e 2100/2200.

Ao concluir uma página, a Gateway grava atomicamente a conclusão da tarefa, as novas ligações, a sequência global e a entrada do *outbox* antes de confirmar ao Downloader. Cada Barrel aplica apenas a sequência seguinte e persiste a atualização; números repetidos são ignorados e lacunas são rejeitadas. A Gateway volta a enviar as entradas em falta por ordem no arranque e periodicamente. Assim, uma réplica que regresse pode recuperar do log durável. A pesquisa usa réplicas ativas e sincronizadas; uma falha durante a chamada provoca tentativa da réplica seguinte. O cliente RMI volta a resolver o registo e repete falhas de transporte até vinte vezes.

A Gateway é uma instância única: o estado da fila e do *outbox* sobrevive ao reinício, mas os clientes não têm serviço enquanto ela estiver parada. O *outbox* não é compactado e cresce com o índice. A demonstração e os testes foram executados em processos separados na mesma máquina; a configuração para vários hosts está no README, mas não foi validada em duas máquinas físicas.

## 4. Estatísticas

A Gateway conta as dez pesquisas mais comuns e mede a latência por Barrel em décimas de segundo. A página de estado mostra Barrels ativos, sequência, páginas, vocabulário, postings, pesquisas atendidas por réplica, fila e Downloaders ativos. A Gateway notifica listeners por callback RMI; a interface adicional entrega as alterações por SSE, sem atualização periódica.

## 5. Distribuição de tarefas

O grupo é composto por Roberto Silva Cabral (2023233432) e Rui Miguel Mendes de Sousa (2023233496), ambos da PL2. A divisão efetivamente realizada não foi indicada durante a revisão. Como proposta a confirmar pelos elementos: Roberto — Downloaders, crawling e fila; Rui — Barrels, índice e replicação; ambos — Gateway, cliente, estatísticas, integração e validação. Esta secção deve ser ajustada para refletir o trabalho realmente realizado por cada membro.

## 6. Testes e validação

| Teste | Resultado |
|---|---|
| `mvnw.cmd clean package`, compilação `--release 25` e cinco testes JUnit | PASS |
| Ordem, idempotência, rejeição de lacunas, índice, backlinks e recuperação em disco | PASS — JUnit |
| Catch-up, failover, retry da fila após reinício e RMI | PASS — JUnit |
| Distribuição round-robin igual entre dois Barrels saudáveis | PASS — JUnit, seis pesquisas |
| Callback de estatísticas e paginação em grupos de dez | PASS — JUnit |
| Arranque dos sete processos com memória limitada e portas RMI fixas | PASS — Java 25, Windows PowerShell 5.1 |
| Crawling das duas páginas de teste, pesquisa AND e backlinks | PASS — teste HTTP integrado |
| Página de estatísticas e cliente RMI de linha de comandos | PASS — teste integrado |
| Paragem dos processos, leitura de manifesto antigo e deteção de porta ocupada | PASS — Windows PowerShell 5.1 |
| Migração de snapshots antigos do índice invertido | PASS — teste de recuperação local |

A aprendizagem distribuída de *stop words* é específica de grupos de três e não se aplica a este grupo de dois elementos.
