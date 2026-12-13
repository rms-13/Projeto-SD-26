package com.example.googol;

import java.io.IOException;
import java.nio.file.Path;
import java.rmi.RemoteException;
import java.rmi.server.UnicastRemoteObject;
import java.util.*;

public class IndexBarrel extends UnicastRemoteObject implements BarrelRemote {
    private final Path file;
    private final String name;
    private BarrelSnapshot state;

    public IndexBarrel(String name, Path file) throws RemoteException {
        this(name,file,0);
    }

    public IndexBarrel(String name, Path file, int remoteObjectPort) throws RemoteException {
        super(remoteObjectPort);
        this.name = name;
        this.file = file;
        try { this.state = ObjectFiles.read(file, BarrelSnapshot.class, BarrelSnapshot.empty()); }
        catch (IOException e) { throw new RemoteException("Não foi possível carregar o índice persistente", e); }
    }

    @Override public synchronized long lastSequence() { return state.sequence(); }

    @Override public synchronized void apply(UpdateEnvelope update) throws RemoteException {
        if (update.sequence() <= state.sequence()) return;
        if (update.sequence() != state.sequence() + 1)
            throw new RemoteException("Sequência fora de ordem: esperava " + (state.sequence()+1) + ", recebeu " + update.sequence());
        Map<String, PageRecord> pages = new HashMap<>(state.pages());
        pages.put(update.page().url(), update.page());
        BarrelSnapshot next = new BarrelSnapshot(update.sequence(), pages);
        try { ObjectFiles.writeAtomically(file, next); state = next; }
        catch (IOException e) { throw new RemoteException("Falha ao persistir a atualização", e); }
    }

    @Override public synchronized List<SearchHit> search(List<String> terms) {
        List<String> normalized = terms.stream().map(s -> s.toLowerCase(Locale.ROOT)).filter(s -> !s.isBlank()).distinct().toList();
        if (normalized.isEmpty()) return List.of();
        Set<String> candidates=null;
        for(String term:normalized){Set<String> urls=state.inverted().get(term);if(urls==null)return List.of();
            if(candidates==null||urls.size()<candidates.size())candidates=new HashSet<>(urls);}
        for(String term:normalized)candidates.retainAll(state.inverted().get(term));
        return candidates.stream().map(state.pages()::get).filter(Objects::nonNull)
                .map(p -> new SearchHit(p.url(), p.title(), p.snippet(), incoming(p.url()).size()))
                .sorted(Comparator.comparingInt(SearchHit::incomingLinks).reversed().thenComparing(SearchHit::url)).toList();
    }

    @Override public synchronized List<String> backlinks(String url) { return incoming(url).stream().sorted().toList(); }
    private Set<String> incoming(String url) {
        Set<String> result = new HashSet<>();
        state.pages().values().forEach(p -> { if (p.outgoing().contains(url)) result.add(p.url()); });
        return result;
    }
    @Override public synchronized Map<String,Object> stats() {
        return Map.of("pages", state.pages().size(), "terms", state.inverted().size(),
                "postings",state.inverted().values().stream().mapToInt(Set::size).sum(),"sequence", state.sequence(), "barrel", name);
    }
}
