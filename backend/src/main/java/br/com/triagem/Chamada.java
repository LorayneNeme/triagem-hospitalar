package br.com.triagem;

import java.time.LocalDateTime;

/**
 * Uma chamada mostrada no painel da TV.
 *
 * @param id         sequencial; a TV compara com o último que mostrou para saber se há chamada nova
 * @param codigo     "P001"
 * @param tipo       TRIAGEM ou CONSULTA
 * @param destino    "Triagem" ou a sala do atendimento ("Sala 01")
 * @param prioridade cor do paciente; null na chamada para a triagem
 * @param rechamada  true quando é a repetição de uma chamada anterior ("Rechamar")
 */
public record Chamada(
        long id,
        String codigo,
        String nome,
        Tipo tipo,
        String destino,
        Prioridade prioridade,
        LocalDateTime horario,
        boolean rechamada) {

    public enum Tipo {
        TRIAGEM("triagem"),
        CONSULTA("consulta");

        private final String descricao;

        Tipo(String descricao) {
            this.descricao = descricao;
        }

        public String getDescricao() {
            return descricao;
        }

        public static Tipo ler(String texto) {
            for (Tipo tipo : values()) {
                if (tipo.descricao.equalsIgnoreCase(texto) || tipo.name().equalsIgnoreCase(texto)) return tipo;
            }
            throw new IllegalArgumentException("Tipo de chamada inválido: " + texto + ".");
        }
    }

    /** A mesma chamada de novo, com outro id e outro horário. */
    public Chamada repetir(long novoId, LocalDateTime agora) {
        return new Chamada(novoId, codigo, nome, tipo, destino, prioridade, agora, true);
    }
}
