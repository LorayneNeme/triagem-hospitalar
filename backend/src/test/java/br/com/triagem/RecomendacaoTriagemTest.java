package br.com.triagem;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Recomendação de cor e especialidade pela queixa (HashMap de palavras-chave). */
class RecomendacaoTriagemTest {

    private final RecomendacaoTriagem recomendacao = new RecomendacaoTriagem();

    @Test
    void temMaisDe100PalavrasChave() {
        int quantidade = recomendacao.quantidadeRegras();
        assertTrue(quantidade >= 100, "regras: " + quantidade);
    }

    @Test
    void regraMaisGraveVence() {
        // "tosse" é Verde, "febre alta" é Amarelo e "convulsão" é Vermelho: fica o Vermelho.
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar("Tosse, febre alta e convulsão", 30);

        assertEquals(Prioridade.VERMELHO, r.prioridade());
        assertEquals("Clínico Geral", r.especialidade());
        assertEquals(List.of("tosse", "febre", "febre alta", "convulsão"), r.palavrasEncontradas());
        assertTrue(r.justificativa().contains("convulsão"), r.justificativa());
    }

    @Test
    void empateFicaComAPrimeiraEncontrada() {
        // Os dois são Verde; "dor de dente" (Odontologia) aparece antes de "tosse" (Clínico Geral).
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar("dor de dente e tosse", 30);

        assertEquals(Prioridade.VERDE, r.prioridade());
        assertEquals("Odontologia", r.especialidade());
    }

    @Test
    void bigramaETrigramaNoMesmoHashMap() {
        RecomendacaoTriagem.Resultado peito = recomendacao.recomendar("Estou com dor no peito", 40);
        assertEquals(Prioridade.LARANJA, peito.prioridade());
        assertEquals("Cardiologia", peito.especialidade());
        assertEquals(List.of("dor no peito"), peito.palavrasEncontradas());

        // "estou" e "no" somem e "com" fecha a frase: sobram "dor peito", 2 + 1 = 3 consultas, O(k).
        assertEquals(3, peito.consultas());

        RecomendacaoTriagem.Resultado ar = recomendacao.recomendar("falta de ar", 40);
        assertEquals(Prioridade.LARANJA, ar.prioridade());
        assertEquals(3, ar.consultas()); // "falta ar": 2 + 1
    }

    @Test
    void ignoraAcentoEMaiuscula() {
        RecomendacaoTriagem.Resultado semAcento = recomendacao.recomendar("CONVULSAO", 30);
        RecomendacaoTriagem.Resultado comAcento = recomendacao.recomendar("convulsão", 30);
        RecomendacaoTriagem.Resultado misturado = recomendacao.recomendar("Dor No PEITO!", 30);

        assertEquals(Prioridade.VERMELHO, semAcento.prioridade());
        assertEquals(Prioridade.VERMELHO, comAcento.prioridade());
        assertEquals(Prioridade.LARANJA, misturado.prioridade());
        assertEquals("convulsao", RecomendacaoTriagem.normalizar("Convulsão"));
    }

    @Test
    void idosoSobeUmNivel() {
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar("tosse", 80);

        assertEquals(Prioridade.AMARELO, r.prioridade()); // Verde → Amarelo
        assertTrue(r.justificativa().contains("75 anos ou mais"), r.justificativa());

        // Laranja e Vermelho não mudam.
        assertEquals(Prioridade.LARANJA, recomendacao.recomendar("dor no peito", 80).prioridade());
        // 74 anos ainda não sobe.
        assertEquals(Prioridade.VERDE, recomendacao.recomendar("tosse", 74).prioridade());
    }

    @Test
    void bebeSobeUmNivelEVaiParaAPediatria() {
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar("febre alta", 1);

        assertEquals(Prioridade.LARANJA, r.prioridade()); // Amarelo → Laranja
        assertEquals("Pediatria", r.especialidade());
        assertTrue(r.justificativa().contains("menos de 2 anos"), r.justificativa());

        assertEquals(Prioridade.VERDE, recomendacao.recomendar("receita", 0).prioridade()); // Azul → Verde
    }

    @Test
    void criancaDeAte12AnosVaiParaAPediatria() {
        assertEquals("Pediatria", recomendacao.recomendar("dor de garganta", 12).especialidade());
        assertEquals(Prioridade.VERDE, recomendacao.recomendar("dor de garganta", 12).prioridade());
        assertEquals("Clínico Geral", recomendacao.recomendar("dor de garganta", 13).especialidade());

        // Só troca quando a regra é de clínica geral.
        assertEquals("Ortopedia", recomendacao.recomendar("fratura no braço", 8).especialidade());
    }

    @Test
    void justificativaCitaCorEEspecialidadeFinaisUmaVez() {
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar("receita", 0); // Azul → Verde, Pediatria
        String texto = r.justificativa();

        assertTrue(texto.startsWith("Palavra-chave \"receita\""), texto);
        assertTrue(texto.contains("Recomendação: Verde, Pediatria."), texto);
        assertTrue(texto.indexOf("Recomendação:") < texto.indexOf("pela idade"), texto);
        assertFalse(texto.contains("Sugestão"), texto);
        assertFalse(texto.contains("Azul"), texto);
        assertFalse(texto.contains("Clínico Geral"), texto);
    }

    @Test
    void semIdadeNaoAjusta() {
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar("tosse", null);
        assertEquals(Prioridade.VERDE, r.prioridade());
        assertEquals("Clínico Geral", r.especialidade());
    }

    @Test
    void semPalavraConhecidaFicaVerde() {
        RecomendacaoTriagem.Resultado r = recomendacao.recomendar("estou me sentindo estranho", 30);

        assertEquals(Prioridade.VERDE, r.prioridade());
        assertEquals("Clínico Geral", r.especialidade());
        assertEquals(List.of(), r.palavrasEncontradas());
        assertEquals(1, r.consultas()); // só "estranho" é palavra útil
        assertTrue(r.justificativa().contains("Nenhuma palavra-chave reconhecida"), r.justificativa());
        assertTrue(r.justificativa().contains("enfermagem"), r.justificativa());
    }

    @Test
    void recusaQueixaVaziaEIdadeInvalida() {
        assertThrows(IllegalArgumentException.class, () -> recomendacao.recomendar("", 30));
        assertThrows(IllegalArgumentException.class, () -> recomendacao.recomendar("   ", 30));
        assertThrows(IllegalArgumentException.class, () -> recomendacao.recomendar(null, 30));
        assertThrows(IllegalArgumentException.class, () -> recomendacao.recomendar("tosse", -1));
        assertThrows(IllegalArgumentException.class, () -> recomendacao.recomendar("tosse", 131));
    }
}
