package br.com.triagem;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EstatisticasTest {

    @Test
    void semPacientesTudoZero() {
        TriagemService s = new TriagemService();
        assertNull(s.consultarProximo());
        assertNull(s.chamarProximo());

        EstatisticasFila e = s.gerarEstatisticas();
        assertEquals(0, e.total());
        assertEquals(0, e.aguardandoTriagem());
        assertEquals(0, e.aguardandoAtendimento());
        assertEquals(0, e.atendidos());
        assertEquals(Duration.ZERO, e.tempoMedioEspera());
        assertEquals(Duration.ZERO, e.maiorTempoEspera());
        assertEquals(5, e.porCor().size());
        assertEquals(0, e.porCor().get(Prioridade.VERMELHO));
        assertEquals("Heap (PriorityQueue)", e.estrutura());
        assertEquals(0, e.operacoesFila());
        assertEquals(Duration.ZERO, e.tempoExecucaoFila());
        assertEquals(0.0, e.pacientesPorSegundo());
    }

    @Test
    void contaOperacoesDaFilaParaPacientesPorSegundo() {
        // Spec 4.9: classificar = 1 inserção, chamar = 1 remoção, alterar = remoção + inserção.
        TriagemService s = new TriagemService(new FilaArvore(), LocalDateTime::now);
        int a = s.cadastrarPaciente("A", 30).getCodigo();
        int b = s.cadastrarPaciente("B", 30).getCodigo();
        s.classificar(a, 3);
        s.classificar(b, 4);
        s.alterarPrioridade(b, 1, "teste", "");
        s.chamarProximo();
        s.chamarProximo();
        s.chamarProximo(); // fila vazia: não conta

        EstatisticasFila e = s.gerarEstatisticas();
        assertEquals("Árvore (TreeSet)", e.estrutura());
        assertEquals(6, e.operacoesFila());
        assertTrue(e.tempoExecucaoFila().toNanos() >= 0);
        assertTrue(e.pacientesPorSegundo() >= 0);
    }

    @Test
    void pacientesPorSegundoDivideOperacoesPeloTempo() {
        EstatisticasFila e = new EstatisticasFila(0, 0, 0, 0, java.util.Map.of(), Duration.ZERO, Duration.ZERO,
                "Heap (PriorityQueue)", 500, Duration.ofMillis(250));
        assertEquals(2_000.0, e.pacientesPorSegundo(), 1e-9);
    }

    @Test
    void calculaMediaEMaiorEspera() {
        RelogioFalso r = new RelogioFalso(LocalDateTime.of(2026, 10, 13, 13, 20));
        TriagemService s = new TriagemService(r);
        for (int nivel : new int[]{1, 3, 3}) {
            s.classificar(s.cadastrarPaciente("Paciente", 30).getCodigo(), nivel);
        }
        s.cadastrarPaciente("Ainda na triagem", 30);
        r.avancar(Duration.ofMinutes(45));
        s.chamarProximo(); // esperou 45 min
        r.avancar(Duration.ofMinutes(15));
        s.chamarProximo(); // esperou 60 min

        EstatisticasFila e = s.gerarEstatisticas();
        assertEquals(4, e.total());
        assertEquals(1, e.aguardandoTriagem());
        assertEquals(1, e.aguardandoAtendimento());
        assertEquals(2, e.atendidos());
        assertEquals(1, e.porCor().get(Prioridade.VERMELHO));
        assertEquals(2, e.porCor().get(Prioridade.AMARELO)); // quem ainda está na triagem não tem cor
        assertEquals(0, e.porCor().get(Prioridade.AZUL));
        assertEquals(Duration.ofMinutes(52).plusSeconds(30), e.tempoMedioEspera());
        assertEquals(Duration.ofMinutes(60), e.maiorTempoEspera());
    }
}
