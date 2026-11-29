package br.com.triagem;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Serve o site (html/, css/ e js/) pelo mesmo servidor da API, para hospedar tudo num serviço só.
 *
 * A pasta do site mantém a estrutura do repositório: os HTML usam "../css/style.css" e "../js/script.js".
 * Só as pastas html, css e js são servidas; o resto (backend, .git...) dá 404.
 * Caminhos com ".." ou que escapam da pasta (inclusive por link simbólico) também dão 404.
 */
public final class SiteEstatico implements HttpHandler {

    public static final String PAGINA_INICIAL = "/html/index.html";

    private static final Set<String> PASTAS = Set.of("html", "css", "js");

    private static final Map<String, String> TIPOS = Map.ofEntries(
            Map.entry("html", "text/html; charset=utf-8"),
            Map.entry("htm", "text/html; charset=utf-8"),
            Map.entry("css", "text/css; charset=utf-8"),
            Map.entry("js", "text/javascript; charset=utf-8"),
            Map.entry("mjs", "text/javascript; charset=utf-8"),
            Map.entry("json", "application/json; charset=utf-8"),
            Map.entry("map", "application/json; charset=utf-8"),
            Map.entry("txt", "text/plain; charset=utf-8"),
            Map.entry("svg", "image/svg+xml"),
            Map.entry("png", "image/png"),
            Map.entry("jpg", "image/jpeg"),
            Map.entry("jpeg", "image/jpeg"),
            Map.entry("gif", "image/gif"),
            Map.entry("webp", "image/webp"),
            Map.entry("ico", "image/x-icon"),
            Map.entry("woff", "font/woff"),
            Map.entry("woff2", "font/woff2"),
            Map.entry("ttf", "font/ttf"),
            Map.entry("mp3", "audio/mpeg"),
            Map.entry("wav", "audio/wav"),
            Map.entry("ogg", "audio/ogg"));

    private final Path raiz;

    /** @param raiz pasta que contém html/, css/ e js/ */
    public SiteEstatico(Path raiz) throws IOException {
        this.raiz = raiz.toRealPath();
    }

    public Path getRaiz() {
        return raiz;
    }

    /** Tipo (Content-Type) pela extensão; desconhecida → application/octet-stream. */
    static String tipoDoArquivo(String nome) {
        int ponto = nome.lastIndexOf('.');
        String extensao = ponto < 0 ? "" : nome.substring(ponto + 1).toLowerCase(Locale.ROOT);
        return TIPOS.getOrDefault(extensao, "application/octet-stream");
    }

    @Override
    public void handle(HttpExchange troca) throws IOException {
        try {
            String metodo = troca.getRequestMethod();
            String caminho = troca.getRequestURI().getPath(); // já decodificado (%2e%2e → ..)

            if (!metodo.equals("GET") && !metodo.equals("HEAD")) {
                troca.getResponseHeaders().set("Allow", "GET, HEAD");
                enviarTexto(troca, 405, "Método não permitido.");
                return;
            }

            if (caminho == null || caminho.isEmpty() || caminho.equals("/") || caminho.equals("/index.html")
                    || caminho.equals("/html") || caminho.equals("/html/")) {
                troca.getResponseHeaders().set("Location", PAGINA_INICIAL);
                troca.sendResponseHeaders(302, -1);
                return;
            }

            Path arquivo = resolver(caminho);
            if (arquivo == null) {
                enviarTexto(troca, 404, "Página não encontrada.");
                return;
            }

            byte[] corpo = Files.readAllBytes(arquivo);
            var cabecalhos = troca.getResponseHeaders();
            cabecalhos.set("Content-Type", tipoDoArquivo(arquivo.getFileName().toString()));
            cabecalhos.set("Cache-Control", "no-cache"); // o navegador confere a cada acesso: nova versão aparece na hora
            cabecalhos.set("X-Content-Type-Options", "nosniff");

            if (metodo.equals("HEAD")) {
                troca.sendResponseHeaders(200, -1);
                return;
            }

            troca.sendResponseHeaders(200, corpo.length);
            try (OutputStream saida = troca.getResponseBody()) {
                saida.write(corpo);
            }
        } finally {
            troca.close();
        }
    }

    /**
     * Caminho da URL → arquivo dentro da raiz; null se não existe, não é permitido ou escapa da raiz.
     * Ex.: "/css/style.css" → raiz/css/style.css. "/../backend/pom.xml" ou "/html/../backend" → null.
     */
    Path resolver(String caminho) {
        if (caminho.indexOf('\0') >= 0 || caminho.contains("\\")) return null;

        String relativo = caminho.startsWith("/") ? caminho.substring(1) : caminho;
        for (String parte : relativo.split("/")) {
            if (parte.equals("..") || parte.equals(".")) return null;
        }

        int barra = relativo.indexOf('/');
        if (barra <= 0 || !PASTAS.contains(relativo.substring(0, barra))) return null;

        try {
            Path arquivo = raiz.resolve(relativo).normalize();
            if (!arquivo.startsWith(raiz) || !Files.isRegularFile(arquivo)) return null;

            // Link simbólico que aponta para fora da raiz também é recusado.
            Path real = arquivo.toRealPath();
            return real.startsWith(raiz) ? real : null;
        } catch (InvalidPathException | IOException e) {
            return null;
        }
    }

    private static void enviarTexto(HttpExchange troca, int status, String mensagem) throws IOException {
        byte[] corpo = ("<!doctype html><meta charset=\"utf-8\"><title>" + status + "</title><p>" + mensagem
                + " <a href=\"" + PAGINA_INICIAL + "\">Voltar ao início</a></p>").getBytes(StandardCharsets.UTF_8);
        troca.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        if (troca.getRequestMethod().equals("HEAD")) {
            troca.sendResponseHeaders(status, -1);
            return;
        }
        troca.sendResponseHeaders(status, corpo.length);
        try (OutputStream saida = troca.getResponseBody()) {
            saida.write(corpo);
        }
    }
}
