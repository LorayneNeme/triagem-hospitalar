package br.com.triagem;

/**
 * Cores do Protocolo de Manchester, com o tempo máximo de espera de cada uma
 * (contado da classificação até o atendimento). Passou do tempo, o paciente deve ser reavaliado.
 */
public enum Prioridade {
    VERMELHO(1, "Vermelho", 0),
    LARANJA(2, "Laranja", 10),
    AMARELO(3, "Amarelo", 60),
    VERDE(4, "Verde", 120),
    AZUL(5, "Azul", 240);

    private final int nivel;
    private final String descricao;
    private final int tempoMaximoMinutos;

    Prioridade(int nivel, String descricao, int tempoMaximoMinutos) {
        this.nivel = nivel;
        this.descricao = descricao;
        this.tempoMaximoMinutos = tempoMaximoMinutos;
    }

    /** Tempo máximo de espera pelo atendimento, em minutos (Vermelho = 0: atendimento imediato). */
    public int getTempoMaximoMinutos() {
        return tempoMaximoMinutos;
    }

    public int getNivel() {
        return nivel;
    }

    public String getDescricao() {
        return descricao;
    }

    public static Prioridade porNivel(int nivel) {
        for (Prioridade prioridade : values()) {
            if (prioridade.nivel == nivel) return prioridade;
        }
        throw new IllegalArgumentException("Prioridade deve estar entre 1 e 5.");
    }

    /** Aceita o nível ("1") ou o nome da cor ("Vermelho", sem diferenciar maiúsculas), como o site envia. */
    public static Prioridade ler(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new IllegalArgumentException("Informe a prioridade (1 a 5 ou o nome da cor).");
        }

        String valor = texto.trim();

        for (Prioridade prioridade : values()) {
            if (prioridade.descricao.equalsIgnoreCase(valor)) return prioridade;
        }

        try {
            return porNivel(Integer.parseInt(valor));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Prioridade inválida: " + valor + ".");
        }
    }
}
