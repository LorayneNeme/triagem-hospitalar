package br.com.triagem;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Finalização do atendimento, painel da TV e novo dia, direto no TriagemService. */
class PainelNovoDiaTest {

    private static final LocalDateTime INICIO = LocalDateTime.of(2026, 11, 28, 22, 0);

    private final RelogioFalso relogio = new RelogioFalso(INICIO);
    private final TriagemService s = new TriagemService(relogio);

    private Paciente novo(String nome, int nivel, String sala) {
        Paciente p = s.cadastrarPaciente(nome, 30);
        s.classificar(p.getCodigo(), nivel, "Clínico Geral", sala, "");
        relogio.avancar(Duration.ofMinutes(1));
        return p;
    }

    // ---------- Finalização ----------

    @Test
    void finalizarMudaParaAtendidoESegueNasEstatisticas() {
        Paciente ana = novo("Ana", 3, "Sala 01");
        relogio.avancar(Duration.ofMinutes(9));
        s.chamarProximo(); // 22:10, esperou 10 min

        relogio.avancar(Duration.ofMinutes(20));
        assertEquals(ana, s.finalizarAtendimento(ana.getCodigo()));

        assertEquals(StatusPaciente.ATENDIDO, ana.getStatus());
        assertEquals("Atendido", ana.getStatus().getDescricao());
        assertEquals(INICIO.plusMinutes(30), ana.getHorarioFinalizacao());
        assertEquals(Duration.ofMinutes(10), ana.getTempoEspera()); // espera não muda ao finalizar

        EstatisticasFila e = s.gerarEstatisticas();
        assertEquals(1, e.atendidos());
        assertEquals(Duration.ofMinutes(10), e.tempoMedioEspera());
        assertEquals(1, s.contarPorStatus().get(StatusPaciente.ATENDIDO));
        assertEquals(0, s.contarPorStatus().get(StatusPaciente.EM_ATENDIMENTO));
    }

    @Test
    void soFinalizaQuemEstaEmAtendimento() {
        Paciente ana = novo("Ana", 3, "");
        Paciente bia = s.cadastrarPaciente("Bia", 20);

        assertThrows(IllegalStateException.class, () -> s.finalizarAtendimento(ana.getCodigo())); // na fila
        assertThrows(IllegalStateException.class, () -> s.finalizarAtendimento(bia.getCodigo())); // na triagem
        assertThrows(IllegalArgumentException.class, () -> s.finalizarAtendimento(99));

        s.chamarProximo();
        s.finalizarAtendimento(ana.getCodigo());
        assertThrows(IllegalStateException.class, () -> s.finalizarAtendimento(ana.getCodigo())); // duas vezes
    }

    // ---------- Painel ----------

    @Test
    void painelGuardaAsChamadasDaTriagemEDaConsulta() {
        assertNull(s.ultimaChamada());
        assertNull(s.rechamar());

        s.cadastrarPaciente("Ana", 30);
        s.cadastrarPaciente("Bia", 30);
        relogio.avancar(Duration.ofMinutes(5));
        s.chamarParaTriagem();

        Chamada triagem = s.ultimaChamada();
        assertEquals("P001", triagem.codigo());
        assertEquals("Ana", triagem.nome());
        assertEquals(Chamada.Tipo.TRIAGEM, triagem.tipo());
        assertEquals("Triagem", triagem.destino());
        assertEquals(INICIO.plusMinutes(5), triagem.horario());
        assertNull(triagem.prioridade());
        assertEquals(1, s.quantidadeEmTriagem());

        s.classificar(1, 2, "Cardiologia", "Sala 03", "");
        assertEquals(0, s.quantidadeEmTriagem());
        s.chamarProximo();

        Chamada consulta = s.ultimaChamada();
        assertEquals(Chamada.Tipo.CONSULTA, consulta.tipo());
        assertEquals("Sala 03", consulta.destino()); // a sala que a enfermagem informou
        assertEquals(Prioridade.LARANJA, consulta.prioridade());
        assertTrue(consulta.id() > triagem.id());

        Chamada repetida = s.rechamar();
        assertTrue(repetida.rechamada());
        assertEquals("P001", repetida.codigo());
        assertTrue(repetida.id() > consulta.id());
        assertEquals(List.of(repetida, consulta, triagem), s.listarChamadas());
    }

    @Test
    void consultaSemSalaVaiParaOConsultorio() {
        novo("Ana", 4, "");
        s.chamarProximo();
        assertEquals("Consultório", s.ultimaChamada().destino());
    }

    @Test
    void painelGuardaNoMaximoAsUltimasChamadas() {
        for (int i = 0; i < TriagemService.MAX_CHAMADAS + 5; i++) {
            s.cadastrarPaciente("P" + i, 30);
            s.chamarParaTriagem();
        }
        assertEquals(TriagemService.MAX_CHAMADAS, s.listarChamadas().size());
        assertEquals("P025", s.ultimaChamada().codigo());
    }

    // ---------- Novo dia ----------

    @Test
    void novoDiaMantemQuemAguardaETiraOsAtendidos() {
        Paciente atendido = novo("Ana", 3, "Sala 01");
        Paciente finalizado = novo("Bia", 4, "Sala 02");
        Paciente aguardando = novo("Caio", 2, "Sala 03");
        s.alterarPrioridade(aguardando.getCodigo(), 5, "teste", ""); // Caio vai para o fim da fila
        s.chamarProximo(); // Ana
        s.chamarProximo(); // Bia
        s.finalizarAtendimento(finalizado.getCodigo());

        Paciente chamadoTriagem = s.cadastrarPaciente("Davi", 30);
        Paciente naTriagem = s.cadastrarPaciente("Eva", 30);
        s.chamarParaTriagem(); // Davi sai da fila de triagem, sem cor

        relogio.avancar(Duration.ofHours(3)); // passou da meia-noite
        TriagemService.NovoDia dia = s.novoDia();

        assertEquals("2026-11-28", dia.data()); // dia do último atendimento, não o de hoje
        assertEquals(List.of(atendido, finalizado), dia.arquivados());
        assertEquals(3, dia.mantidos());
        assertEquals(List.of(aguardando), s.listarFilaOrdenada());
        // Davi volta para a fila de triagem, no lugar de chegada, e pode ser chamado de novo.
        assertEquals(List.of(chamadoTriagem, naTriagem), s.listarFilaTriagem());
        assertNull(chamadoTriagem.getHorarioChamadaTriagem());
        assertNull(s.ultimaChamada());
        assertNull(s.buscarPaciente(atendido.getCodigo()));
        assertEquals(0, s.gerarEstatisticas().atendidos());

        assertEquals(2L, dia.resumo().get("total"));
        assertEquals(1L, ((Map<?, ?>) dia.resumo().get("riscos")).get("Amarelo"));
        assertEquals(2L, ((Map<?, ?>) dia.resumo().get("idades")).get("30-59"));

        // O código não reinicia.
        assertEquals("P006", s.cadastrarPaciente("Fábio", 30).getCodigoFormatado());

        // Segundo novo dia com a mesma data soma no histórico.
        novo("Gil", 4, "");
        s.chamarProximo(); // o Gil (Verde) entra antes do Caio (Azul)
        TriagemService.NovoDia outro = s.novoDia(LocalDate.of(2026, 11, 28));
        assertEquals(3L, outro.resumo().get("total"));
        assertEquals(1, s.listarHistorico().size());
    }

    @Test
    void novoDiaSemAtendidosNaoMexeNaFila() {
        Paciente ana = novo("Ana", 1, "");
        TriagemService.NovoDia dia = s.novoDia();

        assertEquals(LocalDate.of(2026, 11, 28).toString(), dia.data()); // ninguém atendido: hoje
        assertEquals(List.of(), dia.arquivados());
        assertEquals(List.of(ana), s.listarFilaOrdenada());
        assertEquals(0, s.listarHistorico().size());
    }
}
