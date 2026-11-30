package br.com.triagem;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Regras 1 a 4: reavaliação por tempo, sinais vitais, Vermelho direto e histórico de reclassificações. */
class RegrasClinicasTest {

    private final RelogioFalso relogio = new RelogioFalso(LocalDateTime.of(2026, 11, 30, 8, 0));
    private final TriagemService s = new TriagemService(relogio);
    private final RecomendacaoTriagem rec = new RecomendacaoTriagem();

    private Paciente classificado(String nome, Prioridade cor) {
        Paciente p = s.cadastrarPaciente(nome, 30);
        s.classificar(p.getCodigo(), cor.getNivel());
        return p;
    }

    // ---------- Regra 1: tempo máximo por cor ----------

    @Test
    void tempoMaximoDeCadaCor() {
        assertEquals(0, Prioridade.VERMELHO.getTempoMaximoMinutos());
        assertEquals(10, Prioridade.LARANJA.getTempoMaximoMinutos());
        assertEquals(60, Prioridade.AMARELO.getTempoMaximoMinutos());
        assertEquals(120, Prioridade.VERDE.getTempoMaximoMinutos());
        assertEquals(240, Prioridade.AZUL.getTempoMaximoMinutos());
    }

    @Test
    void atrasadoSoDepoisDoLimiteContadoDaTriagem() {
        relogio.avancar(Duration.ofMinutes(50)); // espera na recepção não conta
        Paciente laranja = classificado("Ana", Prioridade.LARANJA);
        Paciente verde = classificado("Bia", Prioridade.VERDE);

        relogio.avancar(Duration.ofMinutes(10)); // exatamente no limite do Laranja
        assertFalse(laranja.isAtrasado(s.agora()));
        assertTrue(s.listarAtrasados().isEmpty());

        relogio.avancar(Duration.ofMinutes(5));
        assertEquals(List.of(laranja), s.listarAtrasados());
        assertEquals(5, s.minutosAlemDoLimite(laranja));
        assertEquals(0, s.minutosAlemDoLimite(verde));
    }

    @Test
    void vermelhoAtrasaAPartirDeUmMinuto() {
        Paciente vermelho = classificado("Caio", Prioridade.VERMELHO);
        relogio.avancar(Duration.ofSeconds(30));
        assertFalse(vermelho.isAtrasado(s.agora())); // segundos não contam
        relogio.avancar(Duration.ofSeconds(30));
        assertTrue(vermelho.isAtrasado(s.agora()));
        assertEquals(1, s.minutosAlemDoLimite(vermelho));
    }

    @Test
    void atrasoNaoMudaAOrdemDaFilaENemContaQuemJaFoiChamado() {
        Paciente azul = classificado("Azul", Prioridade.AZUL);
        Paciente amarelo = classificado("Amarelo", Prioridade.AMARELO);
        relogio.avancar(Duration.ofMinutes(300)); // os dois passaram do limite

        assertEquals(List.of(amarelo, azul), s.listarFilaOrdenada());
        assertEquals(List.of(amarelo, azul), s.listarAtrasados()); // na ordem da fila

        s.chamarProximo();
        assertEquals(List.of(azul), s.listarAtrasados());
        assertFalse(amarelo.isAtrasado(s.agora()));
    }

    @Test
    void quemAindaNaoFoiClassificadoNaoEstaAtrasado() {
        Paciente p = s.cadastrarPaciente("Dani", 40);
        relogio.avancar(Duration.ofHours(10));
        assertEquals(0, s.minutosAlemDoLimite(p));
    }

    // ---------- Regra 2: sinais vitais ----------

    @Test
    void sinaisForaDaFaixaSaoRecusados() {
        assertThrows(IllegalArgumentException.class, () -> new SinaisVitais(null, 101, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new SinaisVitais(null, null, 50.0, null, null));
        assertThrows(IllegalArgumentException.class, () -> new SinaisVitais(null, null, null, null, 11));
        assertThrows(IllegalArgumentException.class, () -> new SinaisVitais(10, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new SinaisVitais(null, null, null, 300, null));
        assertTrue(SinaisVitais.NENHUM.vazio());
    }

    @Test
    void classificacaoGuardaOsSinais() {
        Paciente p = s.cadastrarPaciente("Eva", 30);
        SinaisVitais sinais = new SinaisVitais(120, 97, 36.8, 80, 2);
        s.classificar(p.getCodigo(), 4, "", "", "", sinais);
        assertEquals(sinais, p.getSinaisVitais());
    }

    @Test
    void semSinaisARecomendacaoNaoMuda() {
        assertEquals(rec.recomendar("tosse", 30).prioridade(),
                rec.recomendar("tosse", 30, SinaisVitais.NENHUM).prioridade());
        assertEquals(Prioridade.VERDE, rec.recomendar("tosse", 30, new SinaisVitais(120, 98, 36.5, 80, 0)).prioridade());
    }

    @Test
    void saturacaoBaixaSobeParaLaranjaERegistraOMotivo() {
        RecomendacaoTriagem.Resultado r = rec.recomendar("tosse", 30, new SinaisVitais(null, 85, null, null, null));
        assertEquals(Prioridade.LARANJA, r.prioridade());
        assertTrue(r.justificativa().contains("saturação 85%"), r.justificativa());
    }

    @Test
    void cadaSinalImpoeSuaCorMinima() {
        assertEquals(Prioridade.LARANJA, rec.recomendar("tosse", 30, new SinaisVitais(85, null, null, null, null)).prioridade());
        assertEquals(Prioridade.LARANJA, rec.recomendar("tosse", 30, new SinaisVitais(180, null, null, null, null)).prioridade());
        assertEquals(Prioridade.VERDE, rec.recomendar("tosse", 30, new SinaisVitais(179, null, null, null, null)).prioridade());
        assertEquals(Prioridade.AMARELO, rec.recomendar("tosse", 30, new SinaisVitais(null, null, 39.0, null, null)).prioridade());
        assertEquals(Prioridade.VERDE, rec.recomendar("tosse", 30, new SinaisVitais(null, null, 38.9, null, null)).prioridade());
        assertEquals(Prioridade.LARANJA, rec.recomendar("tosse", 30, new SinaisVitais(null, null, null, 131, null)).prioridade());
        assertEquals(Prioridade.LARANJA, rec.recomendar("tosse", 30, new SinaisVitais(null, null, null, 39, null)).prioridade());
        assertEquals(Prioridade.LARANJA, rec.recomendar("tosse", 30, new SinaisVitais(null, null, null, null, 8)).prioridade());
        assertEquals(Prioridade.AMARELO, rec.recomendar("tosse", 30, new SinaisVitais(null, null, null, null, 5)).prioridade());
        assertEquals(Prioridade.VERDE, rec.recomendar("tosse", 30, new SinaisVitais(null, null, null, null, 4)).prioridade());
    }

    @Test
    void sinalNuncaBaixaACor() {
        // Vermelho pela queixa continua Vermelho; Amarelo pela queixa não vira Amarelo "de novo" com dor 6.
        assertEquals(Prioridade.VERMELHO, rec.recomendar("convulsão", 30, new SinaisVitais(null, 85, null, null, null)).prioridade());
        RecomendacaoTriagem.Resultado r = rec.recomendar("vômito", 30, new SinaisVitais(null, null, null, null, 6));
        assertEquals(Prioridade.AMARELO, r.prioridade());
        assertFalse(r.justificativa().contains("sinais vitais"));
    }

    // ---------- Regra 3: Vermelho direto ----------

    @Test
    void emergenciaPulaAFilaDeTriagem() {
        Paciente comum = classificado("Comum", Prioridade.LARANJA);
        Paciente esperando = s.cadastrarPaciente("Esperando", 30);
        Paciente emergencia = s.cadastrarEmergencia("Gil", 50, "", "", "Parada cardíaca");

        assertEquals(Prioridade.VERMELHO, emergencia.getPrioridade());
        assertEquals(StatusPaciente.AGUARDANDO_ATENDIMENTO, emergencia.getStatus());
        assertEquals(List.of(esperando), s.listarFilaTriagem());
        assertEquals(List.of(emergencia, comum), s.listarFilaOrdenada());
        assertEquals(emergencia.getHorarioChegada(), emergencia.getHorarioTriagem());
        assertEquals(emergencia, s.buscarPaciente(emergencia.getCodigo()));
    }

    @Test
    void emergenciaValidaOCadastro() {
        assertThrows(IllegalArgumentException.class, () -> s.cadastrarEmergencia(" ", 30, "", "", ""));
        assertTrue(s.listarFilaOrdenada().isEmpty());
    }

    // ---------- Regra 4: histórico de reclassificações ----------

    @Test
    void reclassificacaoFicaNoHistorico() {
        Paciente p = classificado("Hugo", Prioridade.VERDE);
        relogio.avancar(Duration.ofMinutes(7));
        assertTrue(s.alterarPrioridade(p.getCodigo(), 2, " Dor piorou ", "Enf. Rita"));

        Reclassificacao r = p.getReclassificacoes().get(0);
        assertEquals(Prioridade.VERDE, r.anterior());
        assertEquals(Prioridade.LARANJA, r.nova());
        assertEquals(s.agora(), r.horario());
        assertEquals("Dor piorou", r.motivo());
        assertEquals("Enf. Rita", r.responsavel());
        assertEquals(Prioridade.LARANJA, p.getPrioridade());
    }

    @Test
    void motivoVazioNaoAlteraNada() {
        Paciente p = classificado("Ivo", Prioridade.VERDE);
        assertThrows(IllegalArgumentException.class, () -> s.alterarPrioridade(p.getCodigo(), 1, "  ", null));
        assertEquals(Prioridade.VERDE, p.getPrioridade());
        assertTrue(p.getReclassificacoes().isEmpty());
        assertEquals(List.of(p), s.listarFilaOrdenada()); // continua na fila
    }

    @Test
    void limiteDeTresReclassificacoes() {
        Paciente p = classificado("Jó", Prioridade.VERDE);
        s.alterarPrioridade(p.getCodigo(), 3, "a", "");
        s.alterarPrioridade(p.getCodigo(), 2, "b", "");
        s.alterarPrioridade(p.getCodigo(), 3, "c", "");

        assertThrows(IllegalStateException.class, () -> s.alterarPrioridade(p.getCodigo(), 1, "d", ""));
        assertEquals(Prioridade.AMARELO, p.getPrioridade());
        assertEquals(3, p.getReclassificacoes().size());
        assertEquals(List.of(p), s.listarFilaOrdenada());
    }

    @Test
    void mesmaCorERecusadaSemGastarTroca() {
        Paciente p = classificado("Lia", Prioridade.AZUL);
        assertThrows(IllegalArgumentException.class, () -> s.alterarPrioridade(p.getCodigo(), 5, "teste", ""));
        assertTrue(p.getReclassificacoes().isEmpty());
    }

    @Test
    void foraDaFilaDeAtendimentoNaoRegistra() {
        Paciente p = s.cadastrarPaciente("Mel", 30);
        assertFalse(s.alterarPrioridade(p.getCodigo(), 1, "motivo", ""));
        assertTrue(p.getReclassificacoes().isEmpty());
        assertNull(p.getPrioridade());
    }
}
