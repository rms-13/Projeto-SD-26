package com.example.googol;

import java.net.URI;
import java.util.Locale;

public final class UrlTools {
    private UrlTools() {}
    public static String normalize(String raw) {
        try {
            URI u=URI.create(raw.trim()).normalize();
            String scheme=u.getScheme()==null?"https":u.getScheme().toLowerCase(Locale.ROOT);
            String host=u.getHost(); if(host==null) throw new IllegalArgumentException("URL inválido: "+raw);
            if (!scheme.equals("http") && !scheme.equals("https")) throw new IllegalArgumentException("Só são aceites URLs HTTP e HTTPS.");
            String path=u.getPath()==null||u.getPath().isBlank()?"/":u.getPath();
            if(path.length()>1&&path.endsWith("/"))path=path.substring(0,path.length()-1);
            return new URI(scheme,null,host.toLowerCase(Locale.ROOT),u.getPort(),path,u.getQuery(),null).toString();
        } catch (IllegalArgumentException e) { throw e; }
        catch (Exception e) { throw new IllegalArgumentException("URL inválido: "+raw,e); }
    }
}
