package br.com.triagem;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import org.junit.jupiter.api.Test;

class FilaPreferencialTest {

    private static String nomes(List<Paciente> lista) {
        StringBuilder sb = new StringBuilder();
        for (Paciente p : lista) sb.append(p.getNome());
        return sb.toString();
    }

    @Test
    void idade60OuMaisEhPreferencialSozinho() {
        TriagemService t = new TriagemService();
        assertTrue(t.cadastrarPaciente("A", 60, "", "", "").isPreferencial());
        assertFalse(t.cadastrarPaciente("B", 59, "", "", "").isPreferencial());
        assertTrue(t.cadastrarPaciente("C", 25, "", "", "", true).isPreferencial());
    }

    @Test
    void alternaDoisPreferenciaisParaUmComum() {
        TriagemService t = new TriagemService();
        t.cadastrarPaciente("a", 30, "", "", "");
        t.cadastrarPaciente("b", 30, "", "", "");
        t.cadastrarPaciente("P", 70, "", "", "");
        t.cadastrarPaciente("Q", 70, "", "", "");
        t.cadastrarPaciente("R", 70, "", "", "");

        assertEquals("PQaRb", nomes(t.listarFilaTriagem()));
        StringBuilder chamados = new StringBuilder();
        Paciente p;
        while ((p = t.chamarParaTriagem()) != null) chamados.append(p.getNome());
        assertEquals("PQaRb", chamados.toString());
    }

    @Test
    void semPreferenciaisSegueOrdemDeChegada() {
        TriagemService t = new TriagemService();
        t.cadastrarPaciente("a", 30, "", "", "");
        t.cadastrarPaciente("b", 30, "", "", "");
        assertEquals("ab", nomes(t.listarFilaTriagem()));
        assertEquals(2, t.posicaoNaFilaTriagem(2));
    }

    @Test
    void posicaoConsideraAlternancia() {
        TriagemService t = new TriagemService();
        Paciente comum = t.cadastrarPaciente("a", 30, "", "", "");
        t.cadastrarPaciente("P", 80, "", "", "");
        assertEquals(2, t.posicaoNaFilaTriagem(comum.getCodigo()));
        assertEquals("P", t.consultarProximoTriagem().getNome());
    }

    @Test
    void removerPreferencialTiraDaFilaCerta() {
        TriagemService t = new TriagemService();
        Paciente p = t.cadastrarPaciente("P", 80, "", "", "");
        t.cadastrarPaciente("a", 30, "", "", "");
        t.removerPaciente(p.getCodigo());
        assertEquals("a", nomes(t.listarFilaTriagem()));
    }
}
