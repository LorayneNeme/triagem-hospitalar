package br.com.triagem;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Duas filas, como no site:
 * 1. fila de triagem — duas FIFO (ArrayDeque): preferencial (60+, gestante, lactante, PcD) e comum.
 *    A chamada alterna: até PREFERENCIAIS_POR_COMUM preferenciais seguidos, depois um comum,
 *    para a fila comum não parar quando chegam muitos preferenciais;
 * 2. fila de atendimento — FilaAtendimento, ordenada por cor e depois por ordem de chegada.
 *    Além da fila geral, cada especialidade tem a sua (FilaHeap), e a sala é escolhida na hora de chamar:
 *    a sala da especialidade chama o primeiro da fila dela; a Emergência chama o primeiro da fila geral,
 *    desde que seja Vermelho ou Laranja.
 *
 * Tudo fica em memória, nas estruturas de dados: nada é gravado em disco ou banco.
 */
public class TriagemService {
    /** Quantas chamadas o painel guarda (a TV mostra a última e algumas anteriores). */
    static final int MAX_CHAMADAS = 20;

    private final FilaAtendimento fila;

    /** Nome da sala de emergência: atende Vermelho e Laranja de qualquer especialidade. */
    public static final String EMERGENCIA = "Emergência";

    /** Uma sala do pronto-socorro. especialidade null = sala de emergência. */
    public record Sala(String nome, String especialidade) {
    }

    /** Salas fixas do pronto-socorro, na ordem em que aparecem no site. */
    public static final List<Sala> SALAS = List.of(
            new Sala(EMERGENCIA, null),
            new Sala("Sala 01", RecomendacaoTriagem.CLINICO_GERAL),
            new Sala("Sala 02", "Pediatria"),
            new Sala("Sala 03", "Odontologia"),
            new Sala("Sala 04", "Ortopedia"),
            new Sala("Sala 05", "Cardiologia"),
            new Sala("Sala 06", "Ginecologia"));

    /** Fila de cada especialidade (mesma ordem da fila geral). Especialidade sem sala vai para Clínico Geral. */
    private final Map<String, FilaAtendimento> filasPorEspecialidade = new LinkedHashMap<>();

    /** Idade a partir da qual o cadastro é preferencial sozinho (Estatuto da Pessoa Idosa). */
    static final int IDADE_PREFERENCIAL = 60;

    /** Quantos preferenciais podem ser chamados seguidos antes de um comum. */
    static final int PREFERENCIAIS_POR_COMUM = 2;

    private final Deque<Paciente> filaPreferencial = new ArrayDeque<>();

    private final Deque<Paciente> filaComum = new ArrayDeque<>();

    /** Preferenciais chamados desde o último comum. */
    private int preferenciaisSeguidos = 0;

    /** Todos os pacientes, em ordem de cadastro. Busca por código em O(1). */
    private final Map<Integer, Paciente> pacientesPorCodigo = new LinkedHashMap<>();

    private final List<Paciente> atendidos = new ArrayList<>();

    /** Chamadas do painel da TV, da mais antiga para a mais recente. */
    private final Deque<Chamada> chamadas = new ArrayDeque<>();

    /** Resumo de cada dia encerrado pelo "novo dia", por data. */
    private final Map<String, Map<String, Object>> historico = new LinkedHashMap<>();

    private final Supplier<LocalDateTime> relogio;

    private int proximoCodigo = 1;

    private long proximaOrdem = 0;

    private long proximaChamada = 1;

    /** Spec 4.9: quantas operações a fila de atendimento fez e quanto tempo levaram. */
    private long operacoesFila = 0;

    private long nanosFila = 0;

    public TriagemService() {
        this(LocalDateTime::now);
    }

    public TriagemService(Supplier<LocalDateTime> relogio) {
        this(new FilaHeap(), relogio);
    }

    public TriagemService(FilaAtendimento fila, Supplier<LocalDateTime> relogio) {
        this.fila = fila;
        this.relogio = relogio;
        for (Sala sala : SALAS) {
            if (sala.especialidade() != null) filasPorEspecialidade.put(sala.especialidade(), new FilaHeap());
        }
    }

    // ---------- Recepção ----------

    public Paciente cadastrarPaciente(String nome, int idade) {
        return cadastrarPaciente(nome, idade, "", "", "");
    }

    public Paciente cadastrarPaciente(String nome, int idade, String telefone, String endereco, String queixa) {
        return cadastrarPaciente(nome, idade, telefone, endereco, queixa, false);
    }

    /**
     * Cadastra sem cor e coloca no fim da fila de triagem (preferencial ou comum). O código (P001, P002...) é gerado aqui.
     * Quem tem IDADE_PREFERENCIAL anos ou mais é preferencial mesmo sem marcar; a marcação cobre gestante, lactante e PcD.
     */
    public Paciente cadastrarPaciente(String nome, int idade, String telefone, String endereco, String queixa,
                                      boolean preferencial) {
        Paciente paciente = novoPaciente(nome, idade, telefone, endereco, queixa, preferencial);
        filaDe(paciente).addLast(paciente);
        return paciente;
    }

    /**
     * Emergência evidente na recepção (parada, hemorragia...): cadastra e já classifica como Vermelho,
     * sem passar pela fila de triagem. Vai direto para a fila de atendimento: O(log n) no heap e na árvore,
     * O(n) na lista ordenada (a mesma inserção de classificar()).
     */
    public Paciente cadastrarEmergencia(String nome, int idade, String telefone, String endereco, String queixa) {
        Paciente paciente = novoPaciente(nome, idade, telefone, endereco, queixa, false);
        paciente.classificar(Prioridade.VERMELHO, RecomendacaoTriagem.CLINICO_GERAL, "",
                "Emergência: classificado como Vermelho na recepção, sem triagem.", relogio.get());

        long inicio = System.nanoTime();
        inserirNaFila(paciente);
        contarOperacoes(1, inicio);
        return paciente;
    }

    /** Valida, cria e guarda no HashMap (O(1) em média). Não põe em nenhuma fila. */
    private Paciente novoPaciente(String nome, int idade, String telefone, String endereco, String queixa,
                                  boolean preferencial) {
        if (nome == null || nome.isBlank()) {
            throw new IllegalArgumentException("O nome do paciente é obrigatório.");
        }

        if (idade < 0 || idade > 130) {
            throw new IllegalArgumentException("A idade deve estar entre 0 e 130.");
        }

        Paciente paciente = new Paciente(
                proximoCodigo++,
                nome.trim(),
                idade,
                telefone,
                endereco,
                queixa,
                relogio.get(),
                proximaOrdem++
        );

        paciente.marcarPreferencial(preferencial || idade >= IDADE_PREFERENCIAL);
        pacientesPorCodigo.put(paciente.getCodigo(), paciente);
        return paciente;
    }

    // ---------- Fila de triagem ----------

    private Deque<Paciente> filaDe(Paciente paciente) {
        return paciente.isPreferencial() ? filaPreferencial : filaComum;
    }

    /** Fila que será chamada agora, pela regra de alternância. O(1). */
    private Deque<Paciente> proximaFila() {
        if (filaPreferencial.isEmpty()) return filaComum;
        if (filaComum.isEmpty()) return filaPreferencial;
        return preferenciaisSeguidos < PREFERENCIAIS_POR_COMUM ? filaPreferencial : filaComum;
    }

    /** Fila de triagem na ordem em que os pacientes serão chamados (simula a alternância). O(n). */
    public List<Paciente> listarFilaTriagem() {
        List<Paciente> ordem = new ArrayList<>(filaPreferencial.size() + filaComum.size());
        Iterator<Paciente> pref = filaPreferencial.iterator();
        Iterator<Paciente> comum = filaComum.iterator();
        int seguidos = preferenciaisSeguidos;

        while (pref.hasNext() || comum.hasNext()) {
            if (pref.hasNext() && (!comum.hasNext() || seguidos < PREFERENCIAIS_POR_COMUM)) {
                ordem.add(pref.next());
                seguidos++;
            } else {
                ordem.add(comum.next());
                seguidos = 0;
            }
        }
        return ordem;
    }

    public Paciente consultarProximoTriagem() {
        return proximaFila().peekFirst();
    }

    /**
     * Tira o primeiro da fila de triagem para ser classificado; null se a fila estiver vazia.
     * O status passa para "Em triagem" até classificar().
     * A chamada vai para o painel da TV.
     */
    public Paciente chamarParaTriagem() {
        Deque<Paciente> origem = proximaFila();
        Paciente paciente = origem.pollFirst();

        if (paciente != null) {
            preferenciaisSeguidos = origem == filaPreferencial ? preferenciaisSeguidos + 1 : 0;
            paciente.marcarChamadaTriagem(relogio.get());
            registrarChamada(paciente, Chamada.Tipo.TRIAGEM, "Triagem");
        }

        return paciente;
    }

    /** Posição na fila de triagem começando em 1, ou -1 se não estiver nela. O(n). */
    public int posicaoNaFilaTriagem(int codigo) {
        int posicao = 1;

        for (Paciente paciente : listarFilaTriagem()) {
            if (paciente.getCodigo() == codigo) return posicao;
            posicao++;
        }

        return -1;
    }

    /**
     * Retira um paciente que ainda não foi chamado pelo médico (desistiu, cadastro errado...).
     * Vale para quem está na fila de triagem, para quem está em triagem e para quem já foi classificado
     * e aguarda na fila de atendimento.
     * Sai da fila em que estava e do LinkedHashMap: some da lista, da busca e das estatísticas.
     * As chamadas dele também saem do painel da TV, para o Rechamar não anunciar quem já foi embora.
     *
     * @throws IllegalArgumentException código inexistente
     * @throws IllegalStateException    paciente em atendimento ou já atendido
     */
    public Paciente removerPaciente(int codigo) {
        Paciente paciente = pacientesPorCodigo.get(codigo);

        if (paciente == null) {
            throw new IllegalArgumentException("Paciente " + Paciente.formatarCodigo(codigo) + " não encontrado.");
        }

        StatusPaciente status = paciente.getStatus();
        if (status == StatusPaciente.EM_ATENDIMENTO || status == StatusPaciente.ATENDIDO) {
            throw new IllegalStateException("Só dá para remover quem ainda não foi chamado pelo médico ("
                    + paciente.getCodigoFormatado() + " está \"" + status.getDescricao() + "\").");
        }

        if (status == StatusPaciente.AGUARDANDO_ATENDIMENTO) {
            // Heap O(n), árvore O(log n), lista O(n).
            long inicio = System.nanoTime();
            removerDaFila(paciente);
            contarOperacoes(1, inicio);
        } else {
            // O(n): remove(Object) percorre a ArrayDeque do início até achar o paciente e depois
            // fecha o buraco. Não faz nada se ele já tinha sido chamado (já saiu da fila).
            filaDe(paciente).remove(paciente);
        }
        pacientesPorCodigo.remove(codigo); // O(1) em média
        // O(c), c <= MAX_CHAMADAS: tira as chamadas dele do histórico do painel.
        chamadas.removeIf(chamada -> chamada.codigo().equals(paciente.getCodigoFormatado()));
        return paciente;
    }

    public Paciente classificar(int codigo, int nivelPrioridade) {
        return classificar(codigo, nivelPrioridade, "", "", "");
    }

    /**
     * Define a cor e passa o paciente para a fila de atendimento.
     * Funciona para quem foi chamado com chamarParaTriagem() e também para quem ainda está na fila
     * de triagem (o site permite iniciar a triagem de qualquer paciente da lista).
     *
     * @throws IllegalArgumentException código inexistente ou prioridade fora de 1–5
     * @throws IllegalStateException    paciente já classificado
     */
    public Paciente classificar(int codigo, int nivelPrioridade, String especialidade, String sala,
                                String observacao) {
        return classificar(codigo, nivelPrioridade, especialidade, sala, observacao, SinaisVitais.NENHUM);
    }

    /** Igual ao anterior, guardando os sinais vitais medidos na triagem (null = nenhum). */
    public Paciente classificar(int codigo, int nivelPrioridade, String especialidade, String sala,
                                String observacao, SinaisVitais sinais) {
        Paciente paciente = pacientesPorCodigo.get(codigo);

        if (paciente == null) {
            throw new IllegalArgumentException("Paciente " + Paciente.formatarCodigo(codigo) + " não encontrado.");
        }

        // Valida antes de mexer nas filas.
        Prioridade prioridade = Prioridade.porNivel(nivelPrioridade);

        paciente.classificar(prioridade, especialidade, sala, observacao, relogio.get());
        paciente.registrarSinaisVitais(sinais);
        filaDe(paciente).remove(paciente); // O(n); não faz nada se já tinha sido chamado

        long inicio = System.nanoTime();
        inserirNaFila(paciente);
        contarOperacoes(1, inicio);
        return paciente;
    }

    // ---------- Fila de atendimento ----------

    public Paciente consultarProximo() {
        return fila.consultarPrimeiro();
    }

    /**
     * Tira o primeiro da fila geral (removerPrimeiro) e muda o status para "Em atendimento".
     * Null se a fila estiver vazia. Sem sala escolhida: vai para a sala da especialidade dele.
     */
    public Paciente chamarProximo() {
        long inicio = System.nanoTime();
        Paciente paciente = fila.removerPrimeiro();
        if (paciente == null) return null;
        filaDaEspecialidade(paciente).remover(paciente);
        contarOperacoes(1, inicio);
        return iniciarAtendimento(paciente, salaDaEspecialidade(paciente.getEspecialidade()));
    }

    /**
     * A sala ficou livre e chama o próximo dela:
     * - sala de especialidade: o primeiro da fila daquela especialidade (cor, depois chegada);
     * - Emergência: o primeiro da fila geral, só se for Vermelho ou Laranja.
     * Null se não houver ninguém para essa sala.
     *
     * @throws IllegalArgumentException sala inexistente
     */
    public Paciente chamarProximo(String nomeSala) {
        Sala sala = SALAS.stream().filter(s -> s.nome().equalsIgnoreCase(texto(nomeSala))).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Sala \"" + nomeSala + "\" não existe."));

        long inicio = System.nanoTime();
        Paciente paciente;
        if (sala.especialidade() == null) {
            Paciente primeiro = fila.consultarPrimeiro();
            if (primeiro == null || primeiro.getPrioridade().getNivel() > Prioridade.LARANJA.getNivel()) return null;
            paciente = fila.removerPrimeiro();
            filaDaEspecialidade(paciente).remover(paciente);
        } else {
            paciente = filasPorEspecialidade.get(sala.especialidade()).removerPrimeiro();
            if (paciente == null) return null;
            fila.remover(paciente);
        }
        contarOperacoes(2, inicio);
        return iniciarAtendimento(paciente, sala.nome());
    }

    /** Próximo de cada sala, sem tirar ninguém da fila (null = ninguém para ela). */
    public Map<String, Paciente> proximoPorSala() {
        Map<String, Paciente> mapa = new LinkedHashMap<>();
        for (Sala sala : SALAS) {
            Paciente proximo;
            if (sala.especialidade() == null) {
                Paciente primeiro = fila.consultarPrimeiro();
                proximo = primeiro != null && primeiro.getPrioridade().getNivel() <= Prioridade.LARANJA.getNivel()
                        ? primeiro : null;
            } else {
                proximo = filasPorEspecialidade.get(sala.especialidade()).consultarPrimeiro();
            }
            mapa.put(sala.nome(), proximo);
        }
        return mapa;
    }

    private Paciente iniciarAtendimento(Paciente paciente, String sala) {
        // Continua no HashMap: a busca e as estatísticas precisam de quem já foi atendido.
        paciente.definirSala(sala);
        paciente.iniciarAtendimento(relogio.get());
        atendidos.add(paciente);
        registrarChamada(paciente, Chamada.Tipo.CONSULTA, sala);
        return paciente;
    }

    private static String texto(String valor) {
        return valor == null ? "" : valor.trim();
    }

    /** Especialidade sem sala própria (ex.: "Outro") é atendida pelo Clínico Geral. */
    private FilaAtendimento filaDaEspecialidade(Paciente paciente) {
        FilaAtendimento propria = filasPorEspecialidade.get(paciente.getEspecialidade());
        return propria != null ? propria : filasPorEspecialidade.get(RecomendacaoTriagem.CLINICO_GERAL);
    }

    private static String salaDaEspecialidade(String especialidade) {
        for (Sala sala : SALAS) {
            if (especialidade != null && especialidade.equals(sala.especialidade())) return sala.nome();
        }
        return SALAS.get(1).nome(); // Clínico Geral
    }

    private void inserirNaFila(Paciente paciente) {
        fila.inserir(paciente);
        filaDaEspecialidade(paciente).inserir(paciente);
    }

    private void removerDaFila(Paciente paciente) {
        fila.remover(paciente);
        filaDaEspecialidade(paciente).remover(paciente);
    }

    /**
     * Encerra a consulta: o status passa para "Atendido".
     * Continua contando como atendido nas estatísticas (tempo de espera, spec 4.8 e 4.9).
     *
     * @throws IllegalArgumentException código inexistente
     * @throws IllegalStateException    paciente que não está "Em atendimento"
     */
    public Paciente finalizarAtendimento(int codigo) {
        Paciente paciente = pacientesPorCodigo.get(codigo);

        if (paciente == null) {
            throw new IllegalArgumentException("Paciente " + Paciente.formatarCodigo(codigo) + " não encontrado.");
        }

        paciente.finalizarAtendimento(relogio.get());
        return paciente;
    }

    // ---------- Painel da TV ----------

    private void registrarChamada(Paciente paciente, Chamada.Tipo tipo, String destino) {
        adicionarChamada(new Chamada(proximaChamada++, paciente.getCodigoFormatado(), paciente.getNome(), tipo,
                destino, paciente.getPrioridade(), relogio.get(), false));
    }

    private void adicionarChamada(Chamada chamada) {
        chamadas.addLast(chamada);
        while (chamadas.size() > MAX_CHAMADAS) chamadas.removeFirst();
    }

    /** Última chamada (triagem ou consulta); null se ninguém foi chamado hoje. */
    public Chamada ultimaChamada() {
        return chamadas.peekLast();
    }

    /** Chamadas da mais recente para a mais antiga. */
    public List<Chamada> listarChamadas() {
        List<Chamada> lista = new ArrayList<>(chamadas);
        Collections.reverse(lista);
        return lista;
    }

    /** Repete a última chamada no painel (novo id e horário). null se ninguém foi chamado. */
    public Chamada rechamar() {
        Chamada ultima = chamadas.peekLast();
        if (ultima == null) return null;

        Chamada repetida = ultima.repetir(proximaChamada++, relogio.get());
        adicionarChamada(repetida);
        return repetida;
    }

    /** Encontra pacientes em qualquer etapa, inclusive os já chamados. */
    public Paciente buscarPaciente(int codigo) {
        return pacientesPorCodigo.get(codigo);
    }

    /**
     * Posição na fila de atendimento começando em 1, ou -1 se o paciente não está nela.
     * Custo de listarEmOrdem() + O(n): O(n log n) no heap, O(n) na árvore e na lista.
     */
    public int posicaoNaFila(int codigo) {
        Paciente paciente = pacientesPorCodigo.get(codigo);

        if (paciente == null || paciente.getStatus() != StatusPaciente.AGUARDANDO_ATENDIMENTO) {
            return -1;
        }

        return listarFilaOrdenada().indexOf(paciente) + 1;
    }

    /**
     * Reclassifica quem está na fila de atendimento e registra {anterior, nova, horário, motivo, responsável}
     * no histórico do paciente. Devolve false para quem não está na fila de atendimento.
     * Custo: remover + inserir na fila (heap O(n), árvore O(log n), lista O(n)) e O(1) no histórico.
     *
     * @throws IllegalArgumentException nível fora de 1–5, mesma cor atual ou motivo vazio
     * @throws IllegalStateException    paciente já reclassificado Paciente.MAX_RECLASSIFICACOES vezes
     */
    public boolean alterarPrioridade(int codigo, int novaPrioridade, String motivo, String responsavel) {
        Paciente paciente = pacientesPorCodigo.get(codigo);

        if (paciente == null || paciente.getStatus() != StatusPaciente.AGUARDANDO_ATENDIMENTO) {
            return false;
        }

        // Valida antes de mexer na fila, para um erro não deixar o paciente fora dela.
        Prioridade prioridade = Prioridade.porNivel(novaPrioridade);
        if (prioridade == paciente.getPrioridade()) {
            // Mesma cor não é reclassificação: não muda a fila nem gasta uma das 3 trocas.
            throw new IllegalArgumentException("O paciente já está na cor " + prioridade.getDescricao() + ".");
        }
        paciente.verificarReclassificacao(motivo);

        // Remover ANTES de mudar a prioridade: com o paciente ainda dentro do TreeSet
        // ou da lista ordenada, a mudança deixaria a estrutura fora de ordem.
        long inicio = System.nanoTime();
        removerDaFila(paciente);
        paciente.reclassificar(prioridade, motivo, responsavel, relogio.get());
        inserirNaFila(paciente);
        contarOperacoes(2, inicio);

        return true;
    }

    private void contarOperacoes(int quantidade, long inicioNanos) {
        nanosFila += System.nanoTime() - inicioNanos;
        operacoesFila += quantidade;
    }

    public List<Paciente> listarTodos() {
        return new ArrayList<>(pacientesPorCodigo.values());
    }

    public List<Paciente> listarAtendidos() {
        return new ArrayList<>(atendidos);
    }

    public List<Paciente> listarFilaOrdenada() {
        return fila.listarEmOrdem();
    }

    /** Horário atual do relógio do serviço (o dos testes, quando injetado). */
    public LocalDateTime agora() {
        return relogio.get();
    }

    /**
     * Pacientes da fila de atendimento que passaram do tempo máximo da cor (Manchester) e devem ser reavaliados,
     * na ordem da fila. Só consulta: não muda a ordem de ninguém.
     * Custo: listarEmOrdem() (O(n log n) no heap, O(n) na árvore e na lista) + O(n) para filtrar, O(1) por paciente.
     */
    public List<Paciente> listarAtrasados() {
        LocalDateTime agora = relogio.get();
        List<Paciente> atrasados = new ArrayList<>();
        for (Paciente paciente : fila.listarEmOrdem()) {
            if (paciente.isAtrasado(agora)) atrasados.add(paciente);
        }
        return atrasados;
    }

    /** Minutos além do limite da cor para este paciente, pelo relógio do serviço. */
    public long minutosAlemDoLimite(Paciente paciente) {
        return paciente.minutosAlemDoLimite(relogio.get());
    }

    public int quantidadeAguardando() {
        return fila.tamanho();
    }

    public EstatisticasFila gerarEstatisticas() {
        Map<Prioridade, Integer> porCor = new EnumMap<>(Prioridade.class);

        for (Prioridade prioridade : Prioridade.values()) {
            porCor.put(prioridade, 0);
        }

        // Só quem está na fila de triagem; quem já foi chamado conta em "Em triagem" (contarPorStatus).
        int aguardandoTriagem = 0;

        for (Paciente paciente : pacientesPorCodigo.values()) {
            if (paciente.getStatus() == StatusPaciente.AGUARDANDO_TRIAGEM) {
                aguardandoTriagem++;
            } else if (paciente.getPrioridade() != null) {
                porCor.merge(paciente.getPrioridade(), 1, Integer::sum);
            }
        }

        Duration soma = Duration.ZERO;
        Duration maior = Duration.ZERO;

        for (Paciente paciente : atendidos) {
            Duration espera = paciente.getTempoEspera();
            soma = soma.plus(espera);

            if (espera.compareTo(maior) > 0) {
                maior = espera;
            }
        }

        Duration media = atendidos.isEmpty() ? Duration.ZERO : soma.dividedBy(atendidos.size());

        return new EstatisticasFila(
                pacientesPorCodigo.size(),
                aguardandoTriagem,
                fila.tamanho(),
                atendidos.size(),
                porCor,
                media,
                maior,
                fila.nome(),
                operacoesFila,
                Duration.ofNanos(nanosFila)
        );
    }

    /** Quantos pacientes há em cada status, com todos sempre presentes. */
    public Map<StatusPaciente, Integer> contarPorStatus() {
        Map<StatusPaciente, Integer> contagem = new EnumMap<>(StatusPaciente.class);
        for (StatusPaciente status : StatusPaciente.values()) contagem.put(status, 0);
        for (Paciente paciente : pacientesPorCodigo.values()) contagem.merge(paciente.getStatus(), 1, Integer::sum);
        return contagem;
    }

    /** Quantos foram chamados para a triagem e ainda não foram classificados. */
    public int quantidadeEmTriagem() {
        return contarPorStatus().get(StatusPaciente.EM_TRIAGEM);
    }

    public String nomeEstrutura() {
        return fila.nome();
    }

    // ---------- Novo dia ----------

    /**
     * Resultado do "novo dia".
     *
     * @param data       dia encerrado ("2026-11-28")
     * @param arquivados pacientes que saíram (já atendidos)
     * @param mantidos   pacientes que continuam aguardando triagem ou atendimento
     * @param resumo     resumo do dia encerrado, já somado ao que havia no histórico para a mesma data
     */
    public record NovoDia(String data, List<Paciente> arquivados, int mantidos, Map<String, Object> resumo) {
    }

    /** Novo dia usando como data o dia do último atendimento (ou hoje, se ninguém foi atendido). */
    public NovoDia novoDia() {
        return novoDia(null);
    }

    /**
     * Encerra o dia, como o verificarNovoDia() do site:
     * - quem já foi atendido ("Em atendimento" ou "Atendido") sai das listas; o resumo do dia vai para o histórico;
     * - quem aguarda triagem ou atendimento continua, no mesmo lugar da fila;
     * - quem foi chamado para a triagem e não foi classificado volta para a fila de triagem e pode ser chamado de novo;
     * - o painel da TV fica vazio.
     * O código dos pacientes continua a sequência: não repete P001.
     */
    public NovoDia novoDia(LocalDate data) {
        List<Paciente> arquivados = new ArrayList<>(atendidos);

        LocalDate dia = data;
        if (dia == null) {
            dia = relogio.get().toLocalDate();
            LocalDateTime ultimo = null;
            for (Paciente p : arquivados) {
                if (ultimo == null || p.getHorarioAtendimento().isAfter(ultimo)) ultimo = p.getHorarioAtendimento();
            }
            if (ultimo != null) dia = ultimo.toLocalDate();
        }
        String chave = dia.toString();

        for (Paciente p : arquivados) pacientesPorCodigo.remove(p.getCodigo());
        atendidos.clear();

        // Refaz a fila de triagem na ordem de chegada, devolvendo quem tinha sido chamado.
        filaPreferencial.clear();
        filaComum.clear();
        preferenciaisSeguidos = 0;
        for (Paciente p : pacientesPorCodigo.values()) {
            if (p.getStatus() != StatusPaciente.AGUARDANDO_TRIAGEM && p.getStatus() != StatusPaciente.EM_TRIAGEM) continue;

            p.marcarChamadaTriagem(null);
            filaDe(p).addLast(p);
        }

        chamadas.clear();

        Map<String, Object> resumo = resumoDoDia(chave, arquivados);
        if (!arquivados.isEmpty()) {
            Map<String, Object> anterior = historico.get(chave);
            if (anterior != null) resumo = somarResumos(anterior, resumo);
            historico.put(chave, resumo);
        }

        return new NovoDia(chave, arquivados, pacientesPorCodigo.size(), resumo);
    }

    /** Resumos dos dias encerrados, em ordem de data. */
    public List<Map<String, Object>> listarHistorico() {
        List<String> datas = new ArrayList<>(historico.keySet());
        Collections.sort(datas);

        List<Map<String, Object>> lista = new ArrayList<>();
        for (String data : datas) lista.add(historico.get(data));
        return lista;
    }

    /** Mesmo formato do criarResumoDoDia() do site (total, queixas, idades, riscos), mais especialidades e espera. */
    private static Map<String, Object> resumoDoDia(String data, List<Paciente> atendidosDoDia) {
        Map<String, Object> queixas = new LinkedHashMap<>();
        Map<String, Object> idades = new LinkedHashMap<>();
        for (String faixa : List.of("0-12", "13-17", "18-29", "30-59", "60+")) idades.put(faixa, 0L);
        Map<String, Object> riscos = new LinkedHashMap<>();
        for (Prioridade p : Prioridade.values()) riscos.put(p.getDescricao(), 0L);
        Map<String, Object> especialidades = new LinkedHashMap<>();
        long somaEspera = 0;

        for (Paciente p : atendidosDoDia) {
            String queixa = p.getQueixa().isBlank() ? "Não informado" : p.getQueixa();
            queixas.merge(queixa, 1L, (a, b) -> (Long) a + (Long) b);

            int idade = p.getIdade();
            String faixa = idade <= 12 ? "0-12" : idade <= 17 ? "13-17" : idade <= 29 ? "18-29" : idade <= 59 ? "30-59" : "60+";
            idades.merge(faixa, 1L, (a, b) -> (Long) a + (Long) b);

            if (p.getPrioridade() != null) {
                riscos.merge(p.getPrioridade().getDescricao(), 1L, (a, b) -> (Long) a + (Long) b);
            }

            String especialidade = p.getEspecialidade().isBlank() ? "Não informada" : p.getEspecialidade();
            especialidades.merge(especialidade, 1L, (a, b) -> (Long) a + (Long) b);

            somaEspera += p.getTempoEspera().getSeconds();
        }

        Map<String, Object> resumo = new LinkedHashMap<>();
        resumo.put("data", data);
        resumo.put("total", (long) atendidosDoDia.size());
        resumo.put("queixas", queixas);
        resumo.put("idades", idades);
        resumo.put("riscos", riscos);
        resumo.put("especialidades", especialidades);
        resumo.put("somaEsperaSegundos", somaEspera);
        resumo.put("tempoMedioEsperaSegundos", atendidosDoDia.isEmpty() ? 0L : somaEspera / atendidosDoDia.size());
        return resumo;
    }

    /** Dois "novo dia" com a mesma data: soma as contagens em vez de apagar a primeira. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> somarResumos(Map<String, Object> a, Map<String, Object> b) {
        Map<String, Object> soma = new LinkedHashMap<>(a);

        for (Map.Entry<String, Object> item : b.entrySet()) {
            Object atual = soma.get(item.getKey());
            Object novo = item.getValue();

            if (atual instanceof Number x && novo instanceof Number y) {
                soma.put(item.getKey(), x.longValue() + y.longValue());
            } else if (atual instanceof Map<?, ?> x && novo instanceof Map<?, ?> y) {
                soma.put(item.getKey(), somarResumos((Map<String, Object>) x, (Map<String, Object>) y));
            } else {
                soma.put(item.getKey(), novo);
            }
        }

        long total = ((Number) soma.getOrDefault("total", 0L)).longValue();
        long somaEspera = ((Number) soma.getOrDefault("somaEsperaSegundos", 0L)).longValue();
        if (soma.containsKey("tempoMedioEsperaSegundos")) {
            soma.put("tempoMedioEsperaSegundos", total == 0 ? 0L : somaEspera / total);
        }
        return soma;
    }
}
