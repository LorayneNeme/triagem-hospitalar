package br.com.triagem;

import java.util.List;

/**
 * Fila de atendimento ordenada pelo PacienteComparator (prioridade, depois chegada).
 * Cada implementação usa uma estrutura de dados diferente, para comparar o desempenho.
 */
public interface FilaAtendimento {

    void inserir(Paciente paciente);

    /** Próximo a ser atendido, sem remover; null se a fila estiver vazia. */
    Paciente consultarPrimeiro();

    /** Remove e devolve o próximo a ser atendido; null se a fila estiver vazia. */
    Paciente removerPrimeiro();

    /** Remove um paciente específico. Deve ser chamado ANTES de mudar a prioridade dele. */
    boolean remover(Paciente paciente);

    int tamanho();

    /**
     * Procura pelo código percorrendo a estrutura. O(n) nas três implementações: elas são ordenadas
     * por prioridade, não por código. Existe para o benchmark comparar com a busca no HashMap do
     * TriagemService, que é O(1). Devolve null se o paciente não estiver na fila.
     */
    Paciente buscarPorCodigo(int codigo);

    /** Pacientes em ordem de atendimento, sem alterar a fila. */
    List<Paciente> listarEmOrdem();

    String nome();
}
