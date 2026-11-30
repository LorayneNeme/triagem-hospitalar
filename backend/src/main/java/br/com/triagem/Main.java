package br.com.triagem;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Scanner;

public class Main {
    private static final Scanner scanner = new Scanner(System.in);
    private static final TriagemService triagem = new TriagemService();
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm");

    public static void main(String[] args) {
        int opcao;

        do {
            exibirMenu();
            opcao = lerInteiro("Escolha uma opção: ");

            try {
                switch (opcao) {
                    case 1 -> cadastrar();
                    case 2 -> listarFilaTriagem();
                    case 3 -> classificar();
                    case 4 -> consultarProximo();
                    case 5 -> chamarProximo();
                    case 6 -> buscar();
                    case 7 -> alterarPrioridade();
                    case 8 -> listarFila();
                    case 9 -> mostrarEstatisticas();
                    case 10 -> testeDeDesempenho();
                    case 0 -> System.out.println("Sistema encerrado.");
                    default -> System.out.println("Opção inválida.");
                }
            } catch (IllegalArgumentException | IllegalStateException e) {
                System.out.println("Erro: " + e.getMessage());
            }

            System.out.println();
        } while (opcao != 0);
    }

    private static void exibirMenu() {
        System.out.println("======================================");
        System.out.println("     SISTEMA DE TRIAGEM HOSPITALAR");
        System.out.println("======================================");
        System.out.println("--- Recepção e triagem ---");
        System.out.println("1 - Cadastrar paciente");
        System.out.println("2 - Consultar fila de triagem");
        System.out.println("3 - Classificar paciente (triagem)");
        System.out.println("--- Atendimento ---");
        System.out.println("4 - Consultar próximo paciente");
        System.out.println("5 - Chamar próximo paciente");
        System.out.println("6 - Buscar paciente por código");
        System.out.println("7 - Alterar prioridade");
        System.out.println("8 - Consultar fila de atendimento");
        System.out.println("9 - Estatísticas");
        System.out.println("10 - Teste de desempenho das estruturas");
        System.out.println("0 - Sair");
    }

    private static void cadastrar() {
        String nome = lerTexto("Nome: ");
        int idade = lerInteiro("Idade: ");
        String telefone = lerTexto("Telefone (opcional): ");
        String endereco = lerTexto("Endereço (opcional): ");
        String queixa = lerTexto("Queixa principal (opcional): ");

        if (lerTexto("Emergência evidente (vai direto como Vermelho, sem triagem)? s/n: ")
                .toLowerCase().startsWith("s")) {
            Paciente paciente = triagem.cadastrarEmergencia(nome, idade, telefone, endereco, queixa);
            System.out.println("EMERGÊNCIA: " + paciente.getCodigoFormatado() + " - " + paciente.getNome()
                    + " classificado como Vermelho. Posição na fila de atendimento: "
                    + triagem.posicaoNaFila(paciente.getCodigo()));
            return;
        }

        boolean preferencial = idade >= 60
                || lerTexto("Preferencial (gestante, lactante, PcD)? s/n: ").trim().toLowerCase().startsWith("s");

        Paciente paciente = triagem.cadastrarPaciente(nome, idade, telefone, endereco, queixa, preferencial);
        System.out.println("Paciente cadastrado: " + paciente.getCodigoFormatado() + " - " + paciente.getNome()
                + (paciente.isPreferencial() ? " (preferencial)" : ""));
        System.out.println("Status: " + paciente.getStatus().getDescricao()
                + " (posição " + triagem.posicaoNaFilaTriagem(paciente.getCodigo()) + " na triagem)");
    }

    private static void listarFilaTriagem() {
        List<Paciente> pacientes = triagem.listarFilaTriagem();

        if (pacientes.isEmpty()) {
            System.out.println("Ninguém aguardando triagem.");
            return;
        }

        System.out.println("--- FILA DE TRIAGEM (ordem de chegada) ---");
        int posicao = 1;
        for (Paciente paciente : pacientes) {
            System.out.println(posicao++ + ". " + paciente.getCodigoFormatado() + " - " + paciente.getNome()
                    + " | chegada " + hora(paciente.getHorarioChegada())
                    + (paciente.getQueixa().isEmpty() ? "" : " | " + paciente.getQueixa()));
        }
    }

    private static void classificar() {
        Paciente proximo = triagem.consultarProximoTriagem();

        if (proximo == null) {
            System.out.println("Ninguém aguardando triagem.");
            return;
        }

        System.out.println("Próximo da triagem: " + proximo.getCodigoFormatado() + " - " + proximo.getNome());
        String entrada = lerTexto("Código do paciente (Enter para o próximo): ");
        int codigo = entrada.isEmpty() ? proximo.getCodigo() : Paciente.lerCodigo(entrada);

        mostrarPrioridades();
        int prioridade = lerInteiro("Prioridade (1 a 5): ");
        String especialidade = lerTexto("Especialidade (opcional): ");
        String sala = lerTexto("Sala (opcional): ");
        String observacao = lerTexto("Observação (opcional): ");

        System.out.println("Sinais vitais (Enter pula):");
        SinaisVitais sinais = new SinaisVitais(
                lerInteiroOpcional("  Pressão sistólica (mmHg): "),
                lerInteiroOpcional("  Saturação O2 (%): "),
                lerNumeroOpcional("  Temperatura (°C): "),
                lerInteiroOpcional("  Frequência cardíaca (bpm): "),
                lerInteiroOpcional("  Dor (0 a 10): "));

        Paciente paciente = triagem.classificar(codigo, prioridade, especialidade, sala, observacao, sinais);
        System.out.println(paciente.getCodigoFormatado() + " classificado como "
                + paciente.getPrioridade().getDescricao() + ". Posição na fila de atendimento: "
                + triagem.posicaoNaFila(codigo));
    }

    private static void consultarProximo() {
        Paciente paciente = triagem.consultarProximo();
        System.out.println(paciente == null
                ? "Não há pacientes aguardando atendimento."
                : "Próximo paciente: " + paciente);
    }

    private static void chamarProximo() {
        Paciente paciente = triagem.chamarProximo();

        if (paciente == null) {
            System.out.println("Não há pacientes aguardando atendimento.");
            return;
        }

        System.out.println("Próximo paciente:");
        System.out.println(paciente.getCodigoFormatado() + " - " + paciente.getNome());
        System.out.println("Prioridade: " + paciente.getPrioridade().getDescricao());
        System.out.println("Status: " + StatusPaciente.AGUARDANDO_ATENDIMENTO.getDescricao()
                + " → " + paciente.getStatus().getDescricao());
        mostrarHorarios(paciente);
    }

    private static void buscar() {
        int codigo = lerCodigo("Código do paciente (ex.: P025): ");
        Paciente paciente = triagem.buscarPaciente(codigo);

        if (paciente == null) {
            System.out.println("Paciente não encontrado.");
            return;
        }

        System.out.println("Paciente: " + paciente.getCodigoFormatado() + " - " + paciente.getNome());
        System.out.println("Status: " + paciente.getStatus().getDescricao());

        switch (paciente.getStatus()) {
            case AGUARDANDO_TRIAGEM -> {
                int posicao = triagem.posicaoNaFilaTriagem(codigo);
                System.out.println(posicao > 0 ? "Posição na fila de triagem: " + posicao : "Em triagem agora.");
                System.out.println("Chegada: " + hora(paciente.getHorarioChegada()));
            }
            case EM_TRIAGEM -> {
                System.out.println("Em triagem agora.");
                System.out.println("Chegada: " + hora(paciente.getHorarioChegada()));
            }
            case AGUARDANDO_ATENDIMENTO -> {
                System.out.println("Prioridade: " + paciente.getPrioridade().getDescricao());
                System.out.println("Posição na fila: " + triagem.posicaoNaFila(codigo));
                System.out.println("Chegada: " + hora(paciente.getHorarioChegada()));
            }
            case EM_ATENDIMENTO -> {
                System.out.println("Prioridade: " + paciente.getPrioridade().getDescricao());
                mostrarHorarios(paciente);
            }
        }
    }

    private static void alterarPrioridade() {
        int codigo = lerCodigo("Código do paciente (ex.: P025): ");
        Paciente paciente = triagem.buscarPaciente(codigo);

        if (paciente == null || paciente.getStatus() != StatusPaciente.AGUARDANDO_ATENDIMENTO) {
            System.out.println(paciente == null
                    ? "Paciente não encontrado."
                    : "Só dá para alterar quem está na fila de atendimento (status: "
                    + paciente.getStatus().getDescricao() + ").");
            return;
        }

        Prioridade anterior = paciente.getPrioridade();
        System.out.println("Paciente: " + paciente.getCodigoFormatado() + " - " + paciente.getNome());
        System.out.println("Prioridade atual: " + anterior.getNivel() + " - " + anterior.getDescricao());
        mostrarPrioridades();
        mostrarReclassificacoes(paciente);
        int nova = lerInteiro("Nova prioridade (1 a 5): ");
        String motivo = lerTexto("Motivo (obrigatório): ");
        String responsavel = lerTexto("Responsável (opcional): ");

        triagem.alterarPrioridade(codigo, nova, motivo, responsavel);
        System.out.println("Prioridade alterada: " + anterior.getDescricao() + " → "
                + paciente.getPrioridade().getDescricao() + ". Nova posição: " + triagem.posicaoNaFila(codigo));
    }

    private static void listarFila() {
        List<Paciente> pacientes = triagem.listarFilaOrdenada();

        if (pacientes.isEmpty()) {
            System.out.println("Fila de atendimento vazia.");
            return;
        }

        System.out.println("--- FILA DE ATENDIMENTO ---");
        int posicao = 1;
        for (Paciente paciente : pacientes) {
            long alem = triagem.minutosAlemDoLimite(paciente);
            System.out.println(posicao++ + ". " + paciente.getCodigoFormatado() + " "
                    + paciente.getPrioridade().getDescricao() + " - " + paciente.getNome()
                    + (alem > 0 ? "  [REAVALIAR: " + alem + " min além do limite]" : ""));
        }
    }

    private static void mostrarEstatisticas() {
        EstatisticasFila estatisticas = triagem.gerarEstatisticas();

        System.out.println("--- ESTATÍSTICAS ---");
        System.out.println("Total de pacientes: " + estatisticas.total());
        System.out.println("Aguardando triagem: " + estatisticas.aguardandoTriagem());
        System.out.println("Aguardando atendimento: " + estatisticas.aguardandoAtendimento());
        System.out.println("Atendidos: " + estatisticas.atendidos());

        List<Paciente> atrasados = triagem.listarAtrasados();
        System.out.println("Acima do tempo máximo da cor (reavaliar): " + atrasados.size());
        for (Paciente p : atrasados) {
            System.out.println("  " + p.getCodigoFormatado() + " " + p.getPrioridade().getDescricao() + " - "
                    + p.getNome() + " (limite " + p.getPrioridade().getTempoMaximoMinutos() + " min, +"
                    + triagem.minutosAlemDoLimite(p) + " min)");
        }
        System.out.println("Classificados por cor:");

        for (Map.Entry<Prioridade, Integer> cor : estatisticas.porCor().entrySet()) {
            System.out.println("  " + cor.getKey().getDescricao() + ": " + cor.getValue());
        }

        System.out.println("Tempo médio de espera: " + formatarMinutos(estatisticas.tempoMedioEspera()));
        System.out.println("Maior tempo de espera: " + formatarMinutos(estatisticas.maiorTempoEspera()));

        System.out.println("--- Desempenho da fila (" + estatisticas.estrutura() + ") ---");
        System.out.println("Operações na fila (inserções e remoções): " + estatisticas.operacoesFila());
        System.out.printf(Locale.forLanguageTag("pt-BR"), "Tempo de execução: %.3f ms%n",
                estatisticas.tempoExecucaoFila().toNanos() / 1e6);
        System.out.printf(Locale.forLanguageTag("pt-BR"), "Pacientes processados por segundo: %,.0f%n",
                estatisticas.pacientesPorSegundo());
    }

    /** Spec 4.9 e 6: mede as três estruturas com n pacientes gerados, sem mexer nos pacientes do sistema. */
    private static void testeDeDesempenho() {
        int n = lerInteiro("Quantidade de pacientes (100 a 1000000): ");
        if (n < 100 || n > 1_000_000) {
            throw new IllegalArgumentException("Escolha entre 100 e 1000000 pacientes.");
        }

        Locale ptBr = Locale.forLanguageTag("pt-BR");
        System.out.println("--- TESTE DE DESEMPENHO (" + n + " pacientes, cenário equilibrado) ---");
        System.out.printf("%-28s %12s %12s %12s %16s %14s%n",
                "Estrutura", "Inserção ms", "Remoção ms", "Ciclo ms", "Pacientes/s", "Alteração µs");

        for (FilaAtendimento fila : new FilaAtendimento[]{new FilaHeap(), new FilaArvore(), new FilaListaOrdenada()}) {
            if (fila instanceof FilaListaOrdenada && n > 100_000) {
                System.out.printf("%-28s   pulado: acima de 100.000 a lista leva minutos (O(n²))%n", fila.nome());
                continue;
            }

            Benchmark.Resultado r = Benchmark.medir(fila, Cenario.EQUILIBRADO, n, 42L);
            System.out.printf(ptBr, "%-28s %12.2f %12.2f %12.2f %,16.0f %14.3f%n", r.estrutura(), r.insercaoMs(),
                    r.remocaoMs(), r.cicloMs(), r.pacientesPorSegundo(), r.alteracaoUsPorOp());
        }

        System.out.println("Medição única, sem aquecimento. Para os números do relatório use a classe Benchmark.");
    }

    /** Spec 4.8: chegada, início do atendimento e tempo de espera. */
    private static void mostrarHorarios(Paciente paciente) {
        System.out.println("Chegada: " + hora(paciente.getHorarioChegada()));
        System.out.println("Atendimento: " + hora(paciente.getHorarioAtendimento()));
        System.out.println("Tempo de espera: " + formatarMinutos(paciente.getTempoEspera()));
    }

    private static void mostrarReclassificacoes(Paciente paciente) {
        List<Reclassificacao> lista = paciente.getReclassificacoes();
        if (lista.isEmpty()) return;
        System.out.println("Reclassificações (" + lista.size() + " de " + Paciente.MAX_RECLASSIFICACOES + "):");
        for (Reclassificacao r : lista) {
            System.out.println("  " + hora(r.horario()) + " " + r.anterior().getDescricao() + " → "
                    + r.nova().getDescricao() + " | " + r.motivo()
                    + (r.responsavel().isEmpty() ? "" : " | " + r.responsavel()));
        }
    }

    private static Integer lerInteiroOpcional(String mensagem) {
        Double numero = lerNumeroOpcional(mensagem);
        return numero == null ? null : (int) Math.round(numero);
    }

    /** Número opcional (aceita vírgula); Enter devolve null. */
    private static Double lerNumeroOpcional(String mensagem) {
        while (true) {
            String texto = lerTexto(mensagem);
            if (texto.isEmpty()) return null;
            try {
                return Double.parseDouble(texto.replace(',', '.'));
            } catch (NumberFormatException e) {
                System.out.println("Digite um número ou Enter para pular.");
            }
        }
    }

    private static String hora(LocalDateTime horario) {
        return horario.format(HORA);
    }

    private static String formatarMinutos(Duration duracao) {
        return duracao.toMinutes() + " minutos";
    }

    private static void mostrarPrioridades() {
        System.out.println("1 - Vermelho (maior prioridade)");
        System.out.println("2 - Laranja");
        System.out.println("3 - Amarelo");
        System.out.println("4 - Verde");
        System.out.println("5 - Azul (menor prioridade)");
    }

    private static String lerTexto(String mensagem) {
        System.out.print(mensagem);
        return scanner.nextLine().trim();
    }

    /** Aceita "P025", "p25" ou "25". */
    private static int lerCodigo(String mensagem) {
        while (true) {
            try {
                return Paciente.lerCodigo(lerTexto(mensagem));
            } catch (IllegalArgumentException e) {
                System.out.println(e.getMessage());
            }
        }
    }

    private static int lerInteiro(String mensagem) {
        while (true) {
            try {
                return Integer.parseInt(lerTexto(mensagem));
            } catch (NumberFormatException e) {
                System.out.println("Digite um número inteiro válido.");
            }
        }
    }
}
