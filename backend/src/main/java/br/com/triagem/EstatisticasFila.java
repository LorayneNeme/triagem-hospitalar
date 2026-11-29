package br.com.triagem;

import java.time.Duration;
import java.util.Map;

/**
 * Retrato das filas num instante.
 *
 * @param total                 todos os pacientes cadastrados na recepção
 * @param aguardandoTriagem     na fila de triagem, ainda não chamados
 * @param aguardandoAtendimento classificados, na fila de atendimento
 * @param atendidos             já chamados pelo médico
 * @param porCor                pacientes classificados de cada cor (aguardando + atendidos), com as 5 cores sempre presentes
 * @param tempoMedioEspera      média dos atendidos, da chegada ao atendimento; Duration.ZERO se ninguém foi atendido
 * @param maiorTempoEspera      maior espera entre os atendidos; Duration.ZERO se ninguém foi atendido
 * @param estrutura             nome da estrutura da fila de atendimento (heap, árvore ou lista)
 * @param operacoesFila         inserções e remoções feitas na fila de atendimento desde o início
 * @param tempoExecucaoFila     tempo de CPU gasto nessas operações (medido com System.nanoTime)
 */
public record EstatisticasFila(
        int total,
        int aguardandoTriagem,
        int aguardandoAtendimento,
        int atendidos,
        Map<Prioridade, Integer> porCor,
        Duration tempoMedioEspera,
        Duration maiorTempoEspera,
        String estrutura,
        long operacoesFila,
        Duration tempoExecucaoFila) {

    /** Pacientes que a estrutura processa por segundo (operações / tempo de execução); 0 sem medição. */
    public double pacientesPorSegundo() {
        long nanos = tempoExecucaoFila.toNanos();
        return nanos == 0 ? 0 : operacoesFila / (nanos / 1e9);
    }
}
