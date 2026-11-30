package br.com.triagem;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * API HTTP do TriagemService, para o site chamar com fetch(). Também serve o próprio site
 * (html/, css/, js/), para hospedar tudo num serviço só.
 * Usa o servidor que já vem no JDK (com.sun.net.httpserver).
 *
 * Executar: java -jar target/triagem-hospitalar.jar [porta]
 * Variáveis de ambiente (todas opcionais):
 * - PORT            porta (padrão 8080). O argumento da linha de comando tem preferência.
 * - SITE_DIR        pasta com html/, css/ e js/ (padrão: "..", a raiz do repositório quando roda de backend/)
 * - FILA_ESTRUTURA  heap (padrão, PriorityQueue), arvore (TreeSet) ou lista (ArrayList ordenada).
 * Os dados ficam só em memória, nas estruturas de dados: ao parar o servidor, tudo é perdido.
 * Rotas e exemplos: README do backend, seção "API HTTP".
 */
public final class ApiServidor {

    private static final DateTimeFormatter HORARIO = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");

    /** Tamanho máximo dos campos de texto (o site usa os mesmos valores em maxlength). */
    static final int MAX_NOME = 100;
    static final int MAX_TELEFONE = 15;
    static final int MAX_ENDERECO = 200;
    static final int MAX_QUEIXA = 500;
    static final int MAX_ESPECIALIDADE = 60;
    static final int MAX_SALA = 30;
    static final int MAX_OBSERVACAO = 500;
    static final int MAX_MOTIVO = 300;
    static final int MAX_RESPONSAVEL = 100;

    /** Quantas chamadas anteriores o painel devolve, além da última. */
    private static final int CHAMADAS_ANTERIORES = 5;

    private final TriagemService triagem;

    /** HashMap de palavras-chave da queixa; só leitura, montado uma vez. */
    private final RecomendacaoTriagem recomendacao = new RecomendacaoTriagem();

    private ApiServidor(TriagemService triagem) {
        this.triagem = triagem;
    }

    /** Sobe só a API e devolve a instância (para parar: stop(0)). Porta 0 = qualquer porta livre. */
    public static HttpServer iniciar(TriagemService triagem, int porta) throws IOException {
        return iniciar(triagem, porta, null);
    }

    /**
     * Sobe a API em /api e, se pastaSite não for null, o site em / (redireciona para /html/index.html).
     * Escuta em todas as interfaces (0.0.0.0), como o Docker e a hospedagem exigem.
     */
    public static HttpServer iniciar(TriagemService triagem, int porta, Path pastaSite) throws IOException {
        HttpServer servidor = HttpServer.create(new InetSocketAddress(porta), 0); // sem host = 0.0.0.0
        ApiServidor api = new ApiServidor(triagem);
        servidor.createContext("/api", api::atender);
        if (pastaSite != null) servidor.createContext("/", new SiteEstatico(pastaSite));

        // Algumas threads: a TV consulta o painel a cada 2 s enquanto o site carrega arquivos.
        // A API continua atendendo um pedido por vez (synchronized), então as filas não se misturam.
        ExecutorService threads = Executors.newFixedThreadPool(8, tarefa -> {
            Thread thread = new Thread(tarefa, "http-triagem");
            thread.setDaemon(true);
            return thread;
        });
        servidor.setExecutor(threads);
        servidor.start();
        return servidor;
    }

    public static void main(String[] args) throws IOException {
        int porta = args.length > 0 ? Integer.parseInt(args[0]) : lerPorta(System.getenv("PORT"));
        Path pastaSite = encontrarPastaSite(System.getenv("SITE_DIR"));
        FilaAtendimento fila = escolherFila(System.getenv("FILA_ESTRUTURA"));

        TriagemService triagem = new TriagemService(fila, LocalDateTime::now);
        HttpServer servidor = iniciar(triagem, porta, pastaSite);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> servidor.stop(1)));

        System.out.println("Fila de atendimento: " + fila.nome() + " (dados só em memória)");
        System.out.println("Site: " + (pastaSite == null ? "não encontrado (defina SITE_DIR)" : pastaSite.toAbsolutePath().normalize()));
        System.out.println("Servidor em http://localhost:" + porta + "/ e API em /api (Ctrl+C para parar)");
    }

    static int lerPorta(String texto) {
        if (texto == null || texto.isBlank()) return 8080;

        try {
            return Integer.parseInt(texto.trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("PORT inválida: " + texto);
        }
    }

    /** SITE_DIR, ou a primeira de "..", "." que tenha html/index.html. null se não achar. */
    static Path encontrarPastaSite(String siteDir) {
        if (siteDir != null && !siteDir.isBlank()) return Path.of(siteDir.trim());

        for (String candidata : List.of("..", ".")) {
            Path pasta = Path.of(candidata);
            if (Files.isRegularFile(pasta.resolve("html").resolve("index.html"))) return pasta;
        }

        return null;
    }

    static FilaAtendimento escolherFila(String nome) {
        String valor = nome == null ? "" : nome.trim().toLowerCase(Locale.ROOT);

        return switch (valor) {
            case "", "heap" -> new FilaHeap();
            case "arvore", "árvore", "treeset" -> new FilaArvore();
            case "lista", "lista-ordenada", "arraylist" -> new FilaListaOrdenada();
            default -> throw new IllegalArgumentException("FILA_ESTRUTURA deve ser heap, arvore ou lista: " + nome);
        };
    }

    // ---------- Resposta e erros ----------

    private record Resposta(int status, Object corpo, String location) {
        static Resposta ok(Object corpo) {
            return new Resposta(200, corpo, null);
        }

        /** 204 quando a fila está vazia. */
        static Resposta okOuVazio(Object corpo) {
            return corpo == null ? new Resposta(204, null, null) : ok(corpo);
        }
    }

    /** Erro que já sabe o seu código HTTP (404, 405...). */
    private static final class ErroHttp extends RuntimeException {
        private final int status;

        ErroHttp(int status, String mensagem) {
            super(mensagem);
            this.status = status;
        }
    }

    private void atender(HttpExchange troca) throws IOException {
        try {
            Resposta resposta;

            try {
                if ("OPTIONS".equals(troca.getRequestMethod())) {
                    resposta = new Resposta(204, null, null); // preflight do CORS
                } else {
                    synchronized (triagem) {
                        resposta = rotear(troca.getRequestMethod(), troca.getRequestURI().getPath(), troca);
                    }
                }
            } catch (ErroHttp e) {
                resposta = erro(e.status, e.getMessage());
            } catch (IllegalArgumentException e) {
                resposta = erro(400, e.getMessage());
            } catch (IllegalStateException e) {
                resposta = erro(409, e.getMessage());
            } catch (RuntimeException e) {
                resposta = erro(500, "Erro interno: " + e);
            }

            enviar(troca, resposta);
        } finally {
            troca.close();
        }
    }

    private static Resposta erro(int status, String mensagem) {
        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("erro", mensagem);
        return new Resposta(status, corpo, null);
    }

    private static void enviar(HttpExchange troca, Resposta resposta) throws IOException {
        var cabecalhos = troca.getResponseHeaders();
        cabecalhos.set("Access-Control-Allow-Origin", "*");
        cabecalhos.set("Access-Control-Allow-Methods", "GET, POST, PUT, DELETE, OPTIONS");
        cabecalhos.set("Access-Control-Allow-Headers", "Content-Type");
        cabecalhos.set("Access-Control-Max-Age", "86400");
        cabecalhos.set("Cache-Control", "no-store"); // a fila muda a todo momento
        if (resposta.location() != null) cabecalhos.set("Location", resposta.location());

        if (resposta.status() == 204) {
            troca.sendResponseHeaders(204, -1);
            return;
        }

        byte[] corpo = Json.escrever(resposta.corpo()).getBytes(StandardCharsets.UTF_8);
        cabecalhos.set("Content-Type", "application/json; charset=utf-8");
        troca.sendResponseHeaders(resposta.status(), corpo.length);
        try (OutputStream saida = troca.getResponseBody()) {
            saida.write(corpo);
        }
    }

    // ---------- Rotas ----------

    private Resposta rotear(String metodo, String caminho, HttpExchange troca) throws IOException {
        // "/api/pacientes/P001/classificacao" → ["pacientes", "P001", "classificacao"]
        String[] partes = caminho.replaceAll("/+$", "").split("/");
        if (partes.length < 3 || !partes[0].isEmpty() || !partes[1].equals("api")) {
            throw naoEncontrada();
        }
        List<String> rota = List.of(partes).subList(2, partes.length);

        switch (rota.get(0)) {
            case "pacientes" -> {
                if (rota.size() == 1) {
                    if (metodo.equals("GET")) return Resposta.ok(listar(triagem.listarTodos(), false));
                    if (metodo.equals("POST")) return cadastrar(lerCorpo(troca));
                    throw metodoNaoPermitido();
                }

                Paciente paciente = encontrar(rota.get(1));

                if (rota.size() == 2) {
                    if (metodo.equals("GET")) return Resposta.ok(paraJson(paciente, posicao(paciente)));
                    if (metodo.equals("DELETE")) {
                        triagem.removerPaciente(paciente.getCodigo()); // 409 se já foi classificado
                        return Resposta.ok(paraJson(paciente, null)); // fora de qualquer fila
                    }
                    throw metodoNaoPermitido();
                }

                if (rota.size() == 3 && rota.get(2).equals("classificacao")) {
                    exigir(metodo, "POST");
                    return classificar(paciente, lerCorpo(troca));
                }

                if (rota.size() == 3 && rota.get(2).equals("prioridade")) {
                    exigir(metodo, "PUT");
                    return alterarPrioridade(paciente, lerCorpo(troca));
                }

                if (rota.size() == 3 && rota.get(2).equals("finalizacao")) {
                    exigir(metodo, "POST");
                    triagem.finalizarAtendimento(paciente.getCodigo());
                    return Resposta.ok(paraJson(paciente, null));
                }
            }
            case "fila-triagem" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    return Resposta.ok(listar(triagem.listarFilaTriagem(), true));
                }

                if (rota.size() == 2 && rota.get(1).equals("chamar")) {
                    exigir(metodo, "POST");
                    Paciente chamado = triagem.chamarParaTriagem();
                    return Resposta.okOuVazio(chamado == null ? null : paraJson(chamado, null));
                }
            }
            case "fila-atendimento" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    return Resposta.ok(listar(triagem.listarFilaOrdenada(), true));
                }

                if (rota.size() == 2 && rota.get(1).equals("atrasados")) {
                    exigir(metodo, "GET");
                    return Resposta.ok(listar(triagem.listarAtrasados(), false));
                }

                if (rota.size() == 2 && rota.get(1).equals("proximo")) {
                    exigir(metodo, "GET");
                    Paciente proximo = triagem.consultarProximo();
                    return Resposta.okOuVazio(proximo == null ? null : paraJson(proximo, 1));
                }

                if (rota.size() == 2 && rota.get(1).equals("chamar")) {
                    exigir(metodo, "POST");
                    // Com "sala": a sala que ficou livre chama o próximo dela. Sem: o primeiro da fila geral.
                    String sala = texto(lerCorpoOpcional(troca), "sala", "");
                    Paciente chamado = sala.isBlank() ? triagem.chamarProximo() : triagem.chamarProximo(sala);
                    return Resposta.okOuVazio(chamado == null ? null : paraJson(chamado, null));
                }
            }
            case "salas" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    List<Map<String, Object>> salas = new ArrayList<>();
                    Map<String, Paciente> proximos = triagem.proximoPorSala();
                    for (TriagemService.Sala sala : TriagemService.SALAS) {
                        Map<String, Object> json = new LinkedHashMap<>();
                        json.put("nome", sala.nome());
                        json.put("especialidade", sala.especialidade() == null
                                ? "Vermelho e Laranja" : sala.especialidade());
                        Paciente proximo = proximos.get(sala.nome());
                        json.put("proximo", proximo == null ? null : paraJson(proximo, null));
                        salas.add(json);
                    }
                    return Resposta.ok(salas);
                }
            }
            case "estatisticas" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    return Resposta.ok(estatisticas());
                }
            }
            case "painel" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    return Resposta.ok(painel());
                }

                if (rota.size() == 2 && rota.get(1).equals("rechamar")) {
                    exigir(metodo, "POST");
                    Chamada repetida = triagem.rechamar();
                    return Resposta.okOuVazio(repetida == null ? null : paraJson(repetida));
                }
            }
            case "novo-dia" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "POST");
                    return Resposta.ok(novoDia(lerCorpoOpcional(troca)));
                }
            }
            case "historico" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    return Resposta.ok(triagem.listarHistorico());
                }
            }
            case "saude" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    return Resposta.ok(saude());
                }
            }
            case "recomendacao" -> {
                if (rota.size() == 1) {
                    exigir(metodo, "GET");
                    return Resposta.ok(recomendar(lerQuery(troca)));
                }
            }
            default -> {
            }
        }

        throw naoEncontrada();
    }

    private static ErroHttp naoEncontrada() {
        return new ErroHttp(404, "Rota não encontrada.");
    }

    private static ErroHttp metodoNaoPermitido() {
        return new ErroHttp(405, "Método não permitido nesta rota.");
    }

    private static void exigir(String metodo, String esperado) {
        if (!metodo.equals(esperado)) throw metodoNaoPermitido();
    }

    private Paciente encontrar(String codigoTexto) {
        int codigo = Paciente.lerCodigo(codigoTexto); // "A123" → 400
        Paciente paciente = triagem.buscarPaciente(codigo);

        if (paciente == null) {
            throw new ErroHttp(404, "Paciente " + Paciente.formatarCodigo(codigo) + " não encontrado.");
        }

        return paciente;
    }

    private Resposta cadastrar(Map<String, Object> corpo) {
        String nome = limitar(texto(corpo, "nome", null), "nome", MAX_NOME);
        String telefone = limitar(texto(corpo, "telefone", ""), "telefone", MAX_TELEFONE);
        String endereco = limitar(texto(corpo, "endereco", ""), "endereço", MAX_ENDERECO);
        String queixa = exigirTexto(corpo, "queixa", "Informe a queixa.");
        limitar(queixa, "queixa", MAX_QUEIXA);

        int idade = lerIdade(corpo.get("idade"));
        // "emergencia": true → Vermelho direto, sem fila de triagem.
        Paciente paciente = lerPreferencial(corpo.get("emergencia"))
                ? triagem.cadastrarEmergencia(nome, idade, telefone, endereco, queixa)
                : triagem.cadastrarPaciente(nome, idade, telefone, endereco, queixa,
                lerPreferencial(corpo.get("preferencial")));

        return new Resposta(201, paraJson(paciente, posicao(paciente)),
                "/api/pacientes/" + paciente.getCodigoFormatado());
    }

    /** true, "true", "sim" ou "1"; ausente = false. */
    private static boolean lerPreferencial(Object valor) {
        if (valor == null) return false;
        if (valor instanceof Boolean b) return b;
        String t = valor.toString().trim().toLowerCase();
        return t.equals("true") || t.equals("sim") || t.equals("1");
    }

    private Resposta classificar(Paciente paciente, Map<String, Object> corpo) {
        Prioridade prioridade = lerPrioridade(corpo.get("prioridade"));
        String especialidade = limitar(exigirTexto(corpo, "especialidade", "Informe a especialidade."),
                "especialidade", MAX_ESPECIALIDADE);
        String observacao = limitar(texto(corpo, "observacao", ""), "observação", MAX_OBSERVACAO);
        SinaisVitais sinais = lerSinais(corpo::get); // fora da faixa → 400, antes de classificar
        // A sala não é escolhida na triagem: é a que ficar livre e chamar o paciente.
        triagem.classificar(paciente.getCodigo(), prioridade.getNivel(), especialidade, "", observacao, sinais);

        return Resposta.ok(paraJson(paciente, posicao(paciente)));
    }

    private Resposta alterarPrioridade(Paciente paciente, Map<String, Object> corpo) {
        Prioridade prioridade = lerPrioridade(corpo.get("prioridade"));
        String motivo = limitar(texto(corpo, "motivo", ""), "motivo", MAX_MOTIVO);
        String responsavel = limitar(texto(corpo, "responsavel", ""), "responsável", MAX_RESPONSAVEL);

        // Sem motivo → 400; já reclassificado 3 vezes → 409 (IllegalStateException).
        if (!triagem.alterarPrioridade(paciente.getCodigo(), prioridade.getNivel(), motivo, responsavel)) {
            throw new IllegalStateException("Só dá para alterar a prioridade de quem está na fila de atendimento ("
                    + paciente.getCodigoFormatado() + " está \"" + paciente.getStatus().getDescricao() + "\").");
        }

        return Resposta.ok(paraJson(paciente, posicao(paciente)));
    }

    private Map<String, Object> estatisticas() {
        EstatisticasFila e = triagem.gerarEstatisticas();
        Map<StatusPaciente, Integer> porStatus = triagem.contarPorStatus();

        Map<String, Object> porCor = new LinkedHashMap<>();
        e.porCor().forEach((cor, quantidade) -> porCor.put(cor.getDescricao(), quantidade));

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("total", e.total());
        json.put("aguardandoTriagem", e.aguardandoTriagem());
        json.put("emTriagem", triagem.quantidadeEmTriagem());
        json.put("aguardandoAtendimento", e.aguardandoAtendimento());
        json.put("atrasados", triagem.listarAtrasados().size());
        json.put("atendidos", e.atendidos());
        json.put("emAtendimento", porStatus.get(StatusPaciente.EM_ATENDIMENTO));
        json.put("finalizados", porStatus.get(StatusPaciente.ATENDIDO)); // status "Atendido"
        json.put("porCor", porCor);
        json.put("tempoMedioEsperaSegundos", e.tempoMedioEspera().getSeconds());
        json.put("maiorTempoEsperaSegundos", e.maiorTempoEspera().getSeconds());
        json.put("estrutura", e.estrutura());
        json.put("operacoesFila", e.operacoesFila());
        json.put("tempoExecucaoFilaMs", e.tempoExecucaoFila().toNanos() / 1e6);
        json.put("pacientesPorSegundo", Math.round(e.pacientesPorSegundo()));
        return json;
    }

    private Map<String, Object> painel() {
        List<Chamada> chamadas = triagem.listarChamadas(); // da mais recente para a mais antiga

        // Cada paciente aparece uma vez só, na chamada mais recente: quem está na última chamada
        // (ou acabou de ser rechamado) não se repete em "Chamadas anteriores".
        List<Map<String, Object>> anteriores = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        for (int i = 0; i < chamadas.size() && anteriores.size() < CHAMADAS_ANTERIORES; i++) {
            Chamada chamada = chamadas.get(i);
            if (vistos.add(chamada.codigo()) && i > 0) anteriores.add(paraJson(chamada));
        }

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("ultima", chamadas.isEmpty() ? null : paraJson(chamadas.get(0)));
        json.put("anteriores", anteriores);
        json.put("aguardandoTriagem", triagem.listarFilaTriagem().size());
        json.put("aguardandoAtendimento", triagem.quantidadeAguardando());
        json.put("atualizadoEm", horario(LocalDateTime.now()));
        return json;
    }

    private Map<String, Object> novoDia(Map<String, Object> corpo) {
        LocalDate data = null;
        Object valor = corpo.get("data");
        if (valor != null && !String.valueOf(valor).isBlank()) {
            try {
                data = LocalDate.parse(String.valueOf(valor).trim());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("Data inválida: " + valor + ". Use AAAA-MM-DD.");
            }
        }

        TriagemService.NovoDia resultado = triagem.novoDia(data);

        List<String> codigos = new ArrayList<>();
        for (Paciente p : resultado.arquivados()) codigos.add(p.getCodigoFormatado());

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("data", resultado.data());
        json.put("arquivados", codigos.size());
        json.put("codigosArquivados", codigos);
        json.put("mantidos", resultado.mantidos());
        json.put("resumo", resultado.resumo());
        return json;
    }

    /** GET /api/recomendacao?queixa=...&idade=... (idade opcional). */
    private Map<String, Object> recomendar(Map<String, String> query) {
        String idadeTexto = query.get("idade");
        Integer idade = idadeTexto == null || idadeTexto.isBlank() ? null : lerIdade(idadeTexto);

        SinaisVitais sinais = lerSinais(query::get);
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar(query.get("queixa"), idade, sinais); // vazia → 400

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("cor", r.prioridade().getDescricao());
        json.put("nivelPrioridade", r.prioridade().getNivel());
        json.put("especialidade", r.especialidade());
        json.put("justificativa", r.justificativa());
        json.put("palavrasEncontradas", r.palavrasEncontradas());
        json.put("palavrasNegadas", r.palavrasNegadas());
        json.put("consultas", r.consultas());
        return json;
    }

    private Map<String, Object> saude() {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("status", "ok");
        json.put("estrutura", triagem.nomeEstrutura());
        json.put("pacientes", triagem.listarTodos().size());
        json.put("horario", horario(LocalDateTime.now()));
        return json;
    }

    // ---------- Leitura do corpo e da URL ----------

    private static Map<String, Object> lerCorpo(HttpExchange troca) throws IOException {
        String texto;
        try (InputStream entrada = troca.getRequestBody()) {
            texto = new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        }

        return paraObjeto(texto);
    }

    /** Corpo vazio vale {}: rotas em que o corpo é opcional. */
    private static Map<String, Object> lerCorpoOpcional(HttpExchange troca) throws IOException {
        String texto;
        try (InputStream entrada = troca.getRequestBody()) {
            texto = new String(entrada.readAllBytes(), StandardCharsets.UTF_8);
        }

        return texto.isBlank() ? new LinkedHashMap<>() : paraObjeto(texto);
    }

    /**
     * Query string em mapa, decodificada em UTF-8 ("dor%20no%20peito" ou "dor+no+peito" → "dor no peito").
     * Nome repetido: vale o primeiro.
     */
    static Map<String, String> lerQuery(String bruta) {
        Map<String, String> query = new LinkedHashMap<>();
        if (bruta == null || bruta.isEmpty()) return query;

        for (String par : bruta.split("&")) {
            if (par.isEmpty()) continue;

            int igual = par.indexOf('=');
            String nome = igual < 0 ? par : par.substring(0, igual);
            String valor = igual < 0 ? "" : par.substring(igual + 1);

            try {
                query.putIfAbsent(URLDecoder.decode(nome, StandardCharsets.UTF_8),
                        URLDecoder.decode(valor, StandardCharsets.UTF_8));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("Query string inválida: " + par + ".");
            }
        }

        return query;
    }

    private static Map<String, String> lerQuery(HttpExchange troca) {
        return lerQuery(troca.getRequestURI().getRawQuery());
    }

    private static Map<String, Object> paraObjeto(String texto) {
        if (!(Json.ler(texto) instanceof Map<?, ?> mapa)) {
            throw new IllegalArgumentException("O corpo deve ser um objeto JSON, por exemplo {\"nome\": \"Ana\"}.");
        }

        @SuppressWarnings("unchecked")
        Map<String, Object> obj = (Map<String, Object>) mapa;
        return obj;
    }

    /** Campo de texto opcional; números e booleanos viram texto. */
    private static String texto(Map<String, Object> corpo, String campo, String padrao) {
        Object valor = corpo.get(campo);
        return valor == null ? padrao : String.valueOf(valor);
    }

    /** Campo de texto obrigatório: ausente ou só com espaços → 400 com a mensagem dada. */
    private static String exigirTexto(Map<String, Object> corpo, String campo, String mensagem) {
        String valor = texto(corpo, campo, "");
        if (valor.isBlank()) throw new IllegalArgumentException(mensagem);
        return valor.trim();
    }

    /** 400 se o texto passar do tamanho máximo; null passa (o TriagemService valida). */
    private static String limitar(String valor, String campo, int maximo) {
        if (valor != null && valor.trim().length() > maximo) {
            throw new IllegalArgumentException("O campo " + campo + " deve ter no máximo " + maximo + " caracteres.");
        }
        return valor;
    }

    /** Aceita 30 ou "30" (o value de um input do site é sempre texto). */
    private static int lerIdade(Object valor) {
        if (valor == null) {
            throw new IllegalArgumentException("Informe a idade.");
        }

        try {
            long idade = valor instanceof Long numero ? numero : Long.parseLong(String.valueOf(valor).trim());
            if (idade < Integer.MIN_VALUE || idade > Integer.MAX_VALUE) throw new NumberFormatException();
            return (int) idade;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("A idade deve ser um número inteiro: " + valor + ".");
        }
    }

    /**
     * Sinais vitais opcionais, do corpo JSON ou da query string, com os mesmos nomes:
     * pressaoSistolica, saturacao, temperatura, frequenciaCardiaca, dor. Ausente ou "" = não medido.
     */
    private static SinaisVitais lerSinais(java.util.function.Function<String, Object> campo) {
        return new SinaisVitais(
                inteiroOpcional(campo.apply("pressaoSistolica"), "pressão sistólica"),
                inteiroOpcional(campo.apply("saturacao"), "saturação"),
                numeroOpcional(campo.apply("temperatura"), "temperatura"),
                inteiroOpcional(campo.apply("frequenciaCardiaca"), "frequência cardíaca"),
                inteiroOpcional(campo.apply("dor"), "dor"));
    }

    /** 37.5, "37,5" ou "37.5"; null ou "" = não informado. */
    private static Double numeroOpcional(Object valor, String nome) {
        if (valor == null || String.valueOf(valor).isBlank()) return null;
        if (valor instanceof Number n) return n.doubleValue();
        try {
            double numero = Double.parseDouble(String.valueOf(valor).trim().replace(',', '.'));
            if (Double.isNaN(numero) || Double.isInfinite(numero)) throw new NumberFormatException();
            return numero;
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("O campo " + nome + " deve ser um número: " + valor + ".");
        }
    }

    private static Integer inteiroOpcional(Object valor, String nome) {
        Double numero = numeroOpcional(valor, nome);
        if (numero == null) return null;
        if (numero != Math.rint(numero) || Math.abs(numero) > 100_000) {
            throw new IllegalArgumentException("O campo " + nome + " deve ser um número inteiro: " + valor + ".");
        }
        return numero.intValue();
    }

    /** Aceita o nome da cor ("Laranja") ou o nível (2 ou "2"). */
    private static Prioridade lerPrioridade(Object valor) {
        return Prioridade.ler(valor == null ? null : String.valueOf(valor));
    }

    // ---------- Paciente e chamada → JSON ----------

    /** Posição atual na fila em que o paciente está; null se não está em nenhuma. */
    private Integer posicao(Paciente paciente) {
        int posicao = switch (paciente.getStatus()) {
            case AGUARDANDO_TRIAGEM -> triagem.posicaoNaFilaTriagem(paciente.getCodigo());
            case AGUARDANDO_ATENDIMENTO -> triagem.posicaoNaFila(paciente.getCodigo());
            case EM_TRIAGEM, EM_ATENDIMENTO, ATENDIDO -> -1;
        };

        return posicao > 0 ? posicao : null;
    }

    /**
     * Lista de pacientes. Numa fila, a posição é o índice + 1.
     * Na lista geral, as posições são calculadas uma vez para todos (evita O(n²)).
     */
    private List<Map<String, Object>> listar(List<Paciente> pacientes, boolean ehFila) {
        Map<Paciente, Integer> posicoes = new IdentityHashMap<>();

        if (ehFila) {
            for (int i = 0; i < pacientes.size(); i++) posicoes.put(pacientes.get(i), i + 1);
        } else {
            List<Paciente> filaTriagem = triagem.listarFilaTriagem();
            List<Paciente> filaAtendimento = triagem.listarFilaOrdenada();
            for (int i = 0; i < filaTriagem.size(); i++) posicoes.put(filaTriagem.get(i), i + 1);
            for (int i = 0; i < filaAtendimento.size(); i++) posicoes.put(filaAtendimento.get(i), i + 1);
        }

        List<Map<String, Object>> json = new ArrayList<>();
        for (Paciente paciente : pacientes) json.add(paraJson(paciente, posicoes.get(paciente)));
        return json;
    }

    private Map<String, Object> paraJson(Paciente p, Integer posicao) {
        Prioridade prioridade = p.getPrioridade();

        Map<String, Object> json = new LinkedHashMap<>();
        json.put("codigo", p.getCodigoFormatado());
        json.put("nome", p.getNome());
        json.put("idade", p.getIdade());
        json.put("preferencial", p.isPreferencial());
        json.put("telefone", p.getTelefone());
        json.put("endereco", p.getEndereco());
        json.put("queixa", p.getQueixa());
        json.put("prioridade", prioridade == null ? null : prioridade.getDescricao());
        json.put("nivelPrioridade", prioridade == null ? null : prioridade.getNivel());
        json.put("especialidade", p.getEspecialidade());
        json.put("sala", p.getSala());
        json.put("observacao", p.getObservacao());
        json.put("status", p.getStatus().getDescricao());
        json.put("horarioChegada", horario(p.getHorarioChegada()));
        json.put("horarioChamadaTriagem", horario(p.getHorarioChamadaTriagem()));
        json.put("horarioTriagem", horario(p.getHorarioTriagem()));
        json.put("horarioAtendimento", horario(p.getHorarioAtendimento()));
        json.put("horarioFinalizacao", horario(p.getHorarioFinalizacao()));
        json.put("tempoEsperaMinutos",
                p.getHorarioAtendimento() != null ? p.getTempoEspera().toMinutes() : null);
        json.put("posicao", posicao);

        // Regra 1: tempo máximo da cor (Manchester). Só informa, não muda a ordem da fila.
        long alem = triagem.minutosAlemDoLimite(p);
        json.put("tempoMaximoMinutos", prioridade == null ? null : prioridade.getTempoMaximoMinutos());
        json.put("atrasado", alem > 0);
        json.put("minutosAlemDoLimite", alem);

        // Regra 2: sinais vitais da triagem (null = não medido).
        SinaisVitais sv = p.getSinaisVitais();
        Map<String, Object> sinais = new LinkedHashMap<>();
        sinais.put("pressaoSistolica", sv.pressaoSistolica());
        sinais.put("saturacao", sv.saturacao());
        sinais.put("temperatura", sv.temperatura());
        sinais.put("frequenciaCardiaca", sv.frequenciaCardiaca());
        sinais.put("dor", sv.dor());
        json.put("sinaisVitais", sinais);

        // Regra 4: histórico de reclassificações.
        List<Map<String, Object>> historico = new ArrayList<>();
        for (Reclassificacao r : p.getReclassificacoes()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("anterior", r.anterior().getDescricao());
            item.put("nova", r.nova().getDescricao());
            item.put("horario", horario(r.horario()));
            item.put("motivo", r.motivo());
            item.put("responsavel", r.responsavel());
            historico.add(item);
        }
        json.put("reclassificacoes", historico);
        return json;
    }

    private static Map<String, Object> paraJson(Chamada c) {
        Map<String, Object> json = new LinkedHashMap<>();
        json.put("id", c.id());
        json.put("codigo", c.codigo());
        json.put("nome", c.nome());
        json.put("tipo", c.tipo().getDescricao());
        json.put("destino", c.destino());
        json.put("sala", c.tipo() == Chamada.Tipo.CONSULTA ? c.destino() : null);
        json.put("prioridade", c.prioridade() == null ? null : c.prioridade().getDescricao());
        json.put("horario", horario(c.horario()));
        json.put("rechamada", c.rechamada());
        return json;
    }

    private static String horario(LocalDateTime horario) {
        return horario == null ? null : horario.format(HORARIO);
    }
}
