package br.com.triagem;

/**
 * Os três status do site (js/script.js) e mais um, "Atendido", para quando o médico encerra a consulta.
 * No site, "Em atendimento" era o último passo; no backend o atendimento pode ser finalizado.
 */
public enum StatusPaciente {
    AGUARDANDO_TRIAGEM("Aguardando triagem"),
    /** Chamado para a triagem e ainda sem cor. */
    EM_TRIAGEM("Em triagem"),
    AGUARDANDO_ATENDIMENTO("Aguardando atendimento"),
    EM_ATENDIMENTO("Em atendimento"),
    ATENDIDO("Atendido");

    private final String descricao;

    StatusPaciente(String descricao) {
        this.descricao = descricao;
    }

    public String getDescricao() {
        return descricao;
    }
}
