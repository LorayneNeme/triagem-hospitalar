package br.com.triagem;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Duration;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

/** Fila por especialidade: a sala que ficou livre chama o próximo dela; a Emergência chama Vermelho e Laranja. */
class FilaPorSalaTest {
    private LocalDateTime agora = LocalDateTime.of(2026, 11, 30, 9, 0);
    private final TriagemService s = new TriagemService(() -> agora);

    private Paciente novo(String nome, int cor, String especialidade) {
        Paciente p = s.cadastrarPaciente(nome, 30);
        s.classificar(p.getCodigo(), cor, especialidade, "", "");
        agora = agora.plus(Duration.ofMinutes(1));
        return p;
    }

    @Test
    void salaChamaSoASuaEspecialidade() {
        novo("Pedro", 3, "Clínico Geral");
        novo("Pietra", 4, "Odontologia");

        Paciente chamado = s.chamarProximo("Sala 03");
        assertEquals("Pietra", chamado.getNome());
        assertEquals("Sala 03", chamado.getSala());
        assertEquals("Sala 03", s.ultimaChamada().destino());
        // Saiu também da fila geral.
        assertEquals("Pedro", s.consultarProximo().getNome());
        assertEquals(1, s.listarFilaOrdenada().size());
        assertNull(s.chamarProximo("Sala 03"));
    }

    @Test
    void dentroDaEspecialidadeValeCorDepoisChegada() {
        novo("Matheus", 4, "Clínico Geral");
        novo("Pedro", 3, "Clínico Geral");
        novo("Gustavo", 4, "Clínico Geral");

        assertEquals("Pedro", s.chamarProximo("Sala 01").getNome());
        assertEquals("Matheus", s.chamarProximo("Sala 01").getNome());
        assertEquals("Gustavo", s.chamarProximo("Sala 01").getNome());
    }

    @Test
    void emergenciaChamaVermelhoELaranjaDeQualquerEspecialidade() {
        novo("Verde", 4, "Clínico Geral");
        novo("Laranja", 2, "Pediatria");

        assertEquals("Laranja", s.chamarProximo(TriagemService.EMERGENCIA).getNome());
        // Sobrou só Verde: a Emergência não chama.
        assertNull(s.chamarProximo(TriagemService.EMERGENCIA));
        assertNull(s.proximoPorSala().get(TriagemService.EMERGENCIA));
        assertNull(s.chamarProximo("Sala 02")); // a Pediatria também já não tem ninguém
    }

    @Test
    void reclassificarMudaAOrdemNaFilaDaEspecialidade() {
        novo("Ana", 4, "Clínico Geral");
        Paciente bia = novo("Bia", 4, "Clínico Geral");
        s.alterarPrioridade(bia.getCodigo(), 3, "piorou", "enf");

        assertEquals("Bia", s.proximoPorSala().get("Sala 01").getNome());
        assertEquals("Bia", s.chamarProximo("Sala 01").getNome());
    }

    @Test
    void especialidadeSemSalaVaiParaOClinicoGeral() {
        novo("Outro", 4, "Outro");
        assertEquals("Outro", s.chamarProximo("Sala 01").getNome());
    }

    @Test
    void removerTiraDaFilaDaEspecialidade() {
        Paciente ana = novo("Ana", 4, "Pediatria");
        s.removerPaciente(ana.getCodigo());
        assertNull(s.chamarProximo("Sala 02"));
    }

    @Test
    void salaInexistenteEErro() {
        assertThrows(IllegalArgumentException.class, () -> s.chamarProximo("Sala 99"));
    }
}
