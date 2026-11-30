package br.com.triagem;

import java.time.LocalDateTime;

/**
 * Uma alteração de prioridade feita depois da triagem.
 *
 * @param anterior    cor antes da alteração
 * @param nova        cor depois da alteração
 * @param horario     quando foi alterada (relógio do TriagemService)
 * @param motivo      obrigatório
 * @param responsavel quem alterou; "" se não informado
 */
public record Reclassificacao(Prioridade anterior, Prioridade nova, LocalDateTime horario, String motivo,
                              String responsavel) {
}
