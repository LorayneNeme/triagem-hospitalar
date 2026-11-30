package br.com.triagem;

import java.util.ArrayList;
import java.util.List;

/**
 * Sinais vitais medidos na triagem. Todos são opcionais: null = não medido.
 * O construtor valida faixas plausíveis (fora delas é erro de digitação, não um paciente real).
 *
 * @param pressaoSistolica   pressão sistólica em mmHg (40 a 300)
 * @param saturacao          saturação de O2 em % (50 a 100)
 * @param temperatura        temperatura em °C (30 a 45)
 * @param frequenciaCardiaca batimentos por minuto (20 a 250)
 * @param dor                escala de dor de 0 a 10
 */
public record SinaisVitais(Integer pressaoSistolica, Integer saturacao, Double temperatura,
                           Integer frequenciaCardiaca, Integer dor) {

    /** Nenhum sinal medido. */
    public static final SinaisVitais NENHUM = new SinaisVitais(null, null, null, null, null);

    public SinaisVitais {
        faixa(pressaoSistolica, 40, 300, "A pressão sistólica deve estar entre 40 e 300 mmHg.");
        faixa(saturacao, 50, 100, "A saturação deve estar entre 50 e 100%.");
        faixa(temperatura, 30, 45, "A temperatura deve estar entre 30 e 45 °C.");
        faixa(frequenciaCardiaca, 20, 250, "A frequência cardíaca deve estar entre 20 e 250 bpm.");
        faixa(dor, 0, 10, "A dor deve estar entre 0 e 10.");
    }

    private static void faixa(Number valor, double minimo, double maximo, String mensagem) {
        if (valor != null && (valor.doubleValue() < minimo || valor.doubleValue() > maximo)) {
            throw new IllegalArgumentException(mensagem);
        }
    }

    public boolean vazio() {
        return pressaoSistolica == null && saturacao == null && temperatura == null
                && frequenciaCardiaca == null && dor == null;
    }

    /**
     * Cor mínima que cada sinal alterado exige, com o motivo, na ordem dos campos.
     * Ex.: saturação 85 → (Laranja, "saturação 85% (abaixo de 90%)"). Lista vazia = nenhum sinal de alerta.
     */
    public List<Alerta> alertas() {
        List<Alerta> lista = new ArrayList<>();
        if (saturacao != null && saturacao < 90) {
            lista.add(new Alerta(Prioridade.LARANJA, "saturação " + saturacao + "% (abaixo de 90%)"));
        }
        if (pressaoSistolica != null && (pressaoSistolica < 90 || pressaoSistolica >= 180)) {
            lista.add(new Alerta(Prioridade.LARANJA, "pressão sistólica " + pressaoSistolica + " mmHg ("
                    + (pressaoSistolica < 90 ? "abaixo de 90" : "180 ou mais") + ")"));
        }
        if (temperatura != null && temperatura >= 39) {
            lista.add(new Alerta(Prioridade.AMARELO, "temperatura " + temperatura + " °C (39 ou mais)"));
        }
        if (frequenciaCardiaca != null && (frequenciaCardiaca > 130 || frequenciaCardiaca < 40)) {
            lista.add(new Alerta(Prioridade.LARANJA, "frequência cardíaca " + frequenciaCardiaca + " bpm ("
                    + (frequenciaCardiaca > 130 ? "acima de 130" : "abaixo de 40") + ")"));
        }
        if (dor != null && dor >= 8) {
            lista.add(new Alerta(Prioridade.LARANJA, "dor " + dor + "/10 (8 ou mais)"));
        } else if (dor != null && dor >= 5) {
            lista.add(new Alerta(Prioridade.AMARELO, "dor " + dor + "/10 (5 a 7)"));
        }
        return lista;
    }

    /** Um sinal fora do normal e a cor mínima que ele exige. */
    public record Alerta(Prioridade minima, String motivo) {
    }
}
