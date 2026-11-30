package br.com.triagem;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Caminho do paciente, igual ao do site:
 * recepção (sem cor, "Aguardando triagem") → classificação ("Aguardando atendimento") → chamada ("Em atendimento").
 */
public class Paciente {
    private static final Pattern CODIGO = Pattern.compile("[Pp]?(\\d{1,9})");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    // Recepção
    private final int codigo;
    private final String nome;
    private final int idade;
    private final String telefone;
    private final String endereco;
    private final String queixa;
    private final LocalDateTime horarioChegada;
    private final long ordemChegada;
    /** Atendimento preferencial por lei (60+, gestante, lactante, PcD): só muda a ordem da fila de triagem. */
    private boolean preferencial;

    // Triagem
    private LocalDateTime horarioChamadaTriagem; // chamado no painel, ainda sem cor
    private Prioridade prioridade;
    private String especialidade = "";
    private String sala = "";
    private String observacao = "";
    private LocalDateTime horarioTriagem;
    private SinaisVitais sinaisVitais = SinaisVitais.NENHUM;

    /** Máximo de reclassificações por paciente: evita trocar a cor sem parar. */
    static final int MAX_RECLASSIFICACOES = 3;

    /** Histórico de alterações de prioridade, da mais antiga para a mais recente (no máximo 3: inserir O(1)). */
    private final List<Reclassificacao> reclassificacoes = new ArrayList<>();

    // Atendimento
    private StatusPaciente status = StatusPaciente.AGUARDANDO_TRIAGEM;
    private LocalDateTime horarioAtendimento;
    private LocalDateTime horarioFinalizacao;

    /** Paciente que acabou de chegar na recepção: ainda sem cor. */
    public Paciente(int codigo, String nome, int idade, String telefone, String endereco, String queixa,
                    LocalDateTime horarioChegada, long ordemChegada) {
        this.codigo = codigo;
        this.nome = nome;
        this.idade = idade;
        this.telefone = texto(telefone);
        this.endereco = texto(endereco);
        this.queixa = texto(queixa);
        this.horarioChegada = horarioChegada;
        this.ordemChegada = ordemChegada;
    }

    /** Paciente já classificado, triado no instante da chegada. Usado pelo benchmark e pelos testes das filas. */
    public Paciente(int codigo, String nome, int idade, Prioridade prioridade,
                    LocalDateTime horarioChegada, long ordemChegada) {
        this(codigo, nome, idade, "", "", "", horarioChegada, ordemChegada);
        classificar(prioridade, "", "", "", horarioChegada);
    }

    /** "P025", "p25" ou "25" → 25. */
    public static int lerCodigo(String texto) {
        Matcher m = texto == null ? null : CODIGO.matcher(texto.trim());

        if (m == null || !m.matches() || Integer.parseInt(m.group(1)) <= 0) {
            throw new IllegalArgumentException("Código inválido: \"" + texto + "\". Use P025 ou 25.");
        }

        return Integer.parseInt(m.group(1));
    }

    public static String formatarCodigo(int codigo) {
        return String.format("P%03d", codigo);
    }

    void classificar(Prioridade prioridade, String especialidade, String sala, String observacao,
                     LocalDateTime horario) {
        if (status != StatusPaciente.AGUARDANDO_TRIAGEM && status != StatusPaciente.EM_TRIAGEM) {
            throw new IllegalStateException("O paciente " + getCodigoFormatado() + " já foi classificado.");
        }

        this.prioridade = prioridade;
        this.especialidade = texto(especialidade);
        this.sala = texto(sala);
        this.observacao = texto(observacao);
        this.horarioTriagem = horario;
        this.status = StatusPaciente.AGUARDANDO_ATENDIMENTO;
    }

    void registrarSinaisVitais(SinaisVitais sinais) {
        this.sinaisVitais = sinais == null ? SinaisVitais.NENHUM : sinais;
    }

    /**
     * Troca a cor e guarda a alteração no histórico. Quem chama (TriagemService) tira o paciente
     * da fila antes e o põe de volta depois, para a estrutura não ficar fora de ordem.
     *
     * @throws IllegalArgumentException motivo vazio
     * @throws IllegalStateException    já teve MAX_RECLASSIFICACOES alterações
     */
    void reclassificar(Prioridade nova, String motivo, String responsavel, LocalDateTime horario) {
        verificarReclassificacao(motivo);
        reclassificacoes.add(new Reclassificacao(prioridade, nova, horario, motivo.trim(), texto(responsavel)));
        this.prioridade = nova;
    }

    /** Valida sem alterar nada: o service chama antes de mexer na fila. */
    void verificarReclassificacao(String motivo) {
        if (motivo == null || motivo.isBlank()) {
            throw new IllegalArgumentException("Informe o motivo da reclassificação.");
        }
        if (reclassificacoes.size() >= MAX_RECLASSIFICACOES) {
            throw new IllegalStateException("O paciente " + getCodigoFormatado() + " já foi reclassificado "
                    + MAX_RECLASSIFICACOES + " vezes (limite).");
        }
    }

    /**
     * Minutos além do tempo máximo da cor (Manchester), contados desde a classificação.
     * 0 se não está atrasado ou se não está aguardando atendimento. O(1).
     */
    public long minutosAlemDoLimite(LocalDateTime agora) {
        if (status != StatusPaciente.AGUARDANDO_ATENDIMENTO || horarioTriagem == null || prioridade == null) return 0;
        Duration alem = Duration.between(horarioTriagem, agora).minusMinutes(prioridade.getTempoMaximoMinutos());
        // Conta só minutos inteiros: o Vermelho (limite 0) não aparece atrasado nos primeiros segundos.
        return alem.isNegative() ? 0 : alem.toMinutes();
    }

    /** Aguardando atendimento e já passou do tempo máximo da cor: precisa ser reavaliado. */
    public boolean isAtrasado(LocalDateTime agora) {
        return minutosAlemDoLimite(agora) > 0;
    }

    public void iniciarAtendimento(LocalDateTime horario) {
        this.status = StatusPaciente.EM_ATENDIMENTO;
        this.horarioAtendimento = horario;
    }

    /**
     * Marca a chamada no painel para a triagem: o status passa para "Em triagem" até classificar.
     * Com null (novo dia), volta para "Aguardando triagem".
     */
    void marcarChamadaTriagem(LocalDateTime horario) {
        this.horarioChamadaTriagem = horario;
        this.status = horario == null ? StatusPaciente.AGUARDANDO_TRIAGEM : StatusPaciente.EM_TRIAGEM;
    }

    /** Fim da consulta ("Atendido"). Só para quem está "Em atendimento". */
    void finalizarAtendimento(LocalDateTime horario) {
        if (status != StatusPaciente.EM_ATENDIMENTO) {
            throw new IllegalStateException("Só dá para finalizar quem está em atendimento ("
                    + getCodigoFormatado() + " está \"" + status.getDescricao() + "\").");
        }

        this.status = StatusPaciente.ATENDIDO;
        this.horarioFinalizacao = horario;
    }

    /** Da chegada na recepção até o início do atendimento (spec 4.8). */
    public Duration getTempoEspera() {
        if (horarioAtendimento == null) {
            throw new IllegalStateException("O paciente " + getCodigoFormatado() + " ainda não foi atendido.");
        }

        return Duration.between(horarioChegada, horarioAtendimento);
    }

    private static String texto(String valor) {
        return valor == null ? "" : valor.trim();
    }

    public int getCodigo() {
        return codigo;
    }

    public String getCodigoFormatado() {
        return formatarCodigo(codigo);
    }

    public String getNome() {
        return nome;
    }

    public int getIdade() {
        return idade;
    }

    public boolean isPreferencial() {
        return preferencial;
    }

    void marcarPreferencial(boolean preferencial) {
        this.preferencial = preferencial;
    }

    public String getTelefone() {
        return telefone;
    }

    public String getEndereco() {
        return endereco;
    }

    public String getQueixa() {
        return queixa;
    }

    public LocalDateTime getHorarioChegada() {
        return horarioChegada;
    }

    public long getOrdemChegada() {
        return ordemChegada;
    }

    /** null enquanto o paciente não passou pela triagem. */
    public Prioridade getPrioridade() {
        return prioridade;
    }

    public void setPrioridade(Prioridade prioridade) {
        this.prioridade = prioridade;
    }

    public String getEspecialidade() {
        return especialidade;
    }

    /** A sala é definida quando o paciente é chamado (a sala que ficou livre). */
    void definirSala(String sala) {
        this.sala = texto(sala);
    }

    public String getSala() {
        return sala;
    }

    public String getObservacao() {
        return observacao;
    }

    public LocalDateTime getHorarioTriagem() {
        return horarioTriagem;
    }

    public SinaisVitais getSinaisVitais() {
        return sinaisVitais;
    }

    /** Somente leitura. */
    public List<Reclassificacao> getReclassificacoes() {
        return Collections.unmodifiableList(reclassificacoes);
    }

    public StatusPaciente getStatus() {
        return status;
    }

    public LocalDateTime getHorarioAtendimento() {
        return horarioAtendimento;
    }

    /** null enquanto o paciente não foi chamado no painel para a triagem. */
    public LocalDateTime getHorarioChamadaTriagem() {
        return horarioChamadaTriagem;
    }

    /** null enquanto o atendimento não foi finalizado. */
    public LocalDateTime getHorarioFinalizacao() {
        return horarioFinalizacao;
    }

    @Override
    public String toString() {
        String cor = prioridade == null ? "sem classificação" : prioridade.getNivel() + " - " + prioridade.getDescricao();
        return String.format("Código: %s | Nome: %s | Idade: %d | Prioridade: %s | Chegada: %s | Status: %s",
                getCodigoFormatado(), nome, idade, cor, horarioChegada.format(HORA), status.getDescricao());
    }
}
