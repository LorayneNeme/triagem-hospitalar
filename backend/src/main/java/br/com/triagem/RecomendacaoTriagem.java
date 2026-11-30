package br.com.triagem;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sugere a cor e a especialidade a partir da queixa digitada na recepção.
 * É só uma sugestão para a tela de triagem: quem decide a classificação é a enfermagem.
 *
 * Estrutura principal: HashMap de palavra-chave normalizada para uma Regra.
 * Chaves de duas ou três palavras ("falta de ar", "dor no peito") ficam no mesmo HashMap e são achadas
 * testando cada palavra, cada par (bigrama) e cada trio (trigrama) da queixa.
 *
 * Para cobrir as variações de escrita, a queixa e as chaves passam pela MESMA normalização:
 * - minúsculas e sem acento ("Convulsão" e "CONVULSAO" viram "convulsao");
 * - plural vira singular ("vômitos" → "vomito", "convulsões" → "convulsao", "dores" → "dor");
 * - palavras de ligação somem ("dor no peito", "dor peito" e "dor em meu peito" viram "dor peito");
 * - intensificadores ("forte", "muito", "intensa") saem da busca e marcam a frase como intensa;
 * - negação: depois de "sem", "não", "nega"... os termos da mesma frase são ignorados
 *   ("sem febre" não conta febre). Vírgula, ponto, "mas" e "com" encerram a negação.
 * Esses conjuntos pequenos (palavras de ligação, negação, intensidade) também são HashSet: O(1) por palavra.
 *
 * Algoritmo, para uma queixa com k palavras úteis: no máximo 3k consultas ao HashMap, O(k) no total.
 * Percorrer uma lista com as m regras para cada palavra custaria O(k · m); o HashMap evita isso.
 * Fica a regra de maior prioridade (no empate, a primeira encontrada). Depois, ajustes:
 * frase intensa sobe um nível, bebês e idosos sobem um nível, crianças vão para a Pediatria.
 * Por fim, os sinais vitais (se medidos) impõem uma cor mínima: saturação &lt; 90, sistólica &lt; 90 ou &ge; 180,
 * FC &gt; 130 ou &lt; 40 e dor &ge; 8 levam no mínimo a Laranja; temperatura &ge; 39 e dor 5–7, no mínimo a Amarelo.
 * Cada sinal é uma comparação: O(1).
 */
public final class RecomendacaoTriagem {

    /** Textos iguais aos das opções de especialidade do triagem.html. */
    static final String CLINICO_GERAL = "Clínico Geral";
    static final String PEDIATRIA = "Pediatria";
    static final String ODONTOLOGIA = "Odontologia";
    static final String ORTOPEDIA = "Ortopedia";
    static final String CARDIOLOGIA = "Cardiologia";
    static final String GINECOLOGIA = "Ginecologia";

    /** Maior chave do HashMap, em palavras (trigrama). */
    private static final int MAX_PALAVRAS = 3;

    /** Até esta idade (anos), a especialidade de clínica geral vira Pediatria. */
    static final int IDADE_PEDIATRIA = 12;

    /** Palavras de ligação: não ajudam a achar o sintoma e são descartadas. */
    private static final Set<String> LIGACAO = Set.of(
            "de", "do", "da", "dos", "das", "no", "na", "nos", "nas", "em", "o", "a", "os", "as",
            "um", "uma", "uns", "umas", "para", "pra", "pro", "e", "ao", "aos", "pelo", "pela",
            "me", "meu", "minha", "meus", "minhas", "seu", "sua", "esta", "estou", "ta", "to", "tou",
            "ele", "ela", "paciente", "tem", "tenho", "teve", "sente", "sentindo", "mais", "bem", "que");

    /** Depois destas palavras, os sintomas da mesma frase são ignorados. */
    private static final Set<String> NEGACAO = Set.of("sem", "nao", "nega", "negou", "nenhum", "nenhuma", "nunca");

    /** Encerram a frase (como a vírgula): a negação e a intensidade não passam delas. */
    private static final Set<String> QUEBRA = Set.of("mas", "porem", "com", "entretanto");

    /** Deixam a frase "intensa": a regra encontrada nela sobe um nível (até Laranja). */
    private static final Set<String> INTENSIDADE = Set.of(
            "forte", "fortes", "muito", "muita", "intensa", "intenso", "insuportavel", "demais", "severa", "severo");

    private static final Pattern TOKEN = Pattern.compile("[a-z0-9]+|[,.;:!?\\n]");

    /**
     * O que fazer quando uma palavra-chave aparece na queixa.
     *
     * @param termo         a palavra-chave como foi escrita (com acento), para mostrar na tela
     * @param prioridade    cor sugerida
     * @param especialidade uma das opções do select do site
     * @param motivo        explicação curta
     */
    public record Regra(String termo, Prioridade prioridade, String especialidade, String motivo) {
    }

    /**
     * Resultado da recomendação.
     *
     * @param prioridade          cor sugerida, já ajustada
     * @param especialidade       especialidade sugerida, já ajustada pela idade
     * @param justificativa       por que essa cor e essa especialidade
     * @param palavrasEncontradas termos da queixa que estão no HashMap, na ordem em que apareceram
     * @param palavrasNegadas     termos encontrados mas negados ("sem febre"), que não contaram
     * @param consultas           quantas buscas foram feitas no HashMap
     */
    public record Resultado(Prioridade prioridade, String especialidade, String justificativa,
                            List<String> palavrasEncontradas, List<String> palavrasNegadas, int consultas) {
    }

    /** Palavra útil da queixa, já normalizada, com a frase a que pertence. */
    private record Palavra(String texto, int frase, boolean negada, boolean negadora) {
    }

    /** Queixa pronta para a busca. */
    private record Analise(List<Palavra> palavras, Set<Integer> frasesIntensas) {
    }

    private final Map<String, Regra> regras = new HashMap<>();

    public RecomendacaoTriagem() {
        // Vermelho: risco imediato de vida.
        regra("parada cardíaca", Prioridade.VERMELHO, CARDIOLOGIA, "possível parada cardíaca");
        regra("parada respiratória", Prioridade.VERMELHO, CLINICO_GERAL, "possível parada respiratória");
        regra("não respira", Prioridade.VERMELHO, CLINICO_GERAL, "paciente sem respirar");
        regra("não está respirando", Prioridade.VERMELHO, CLINICO_GERAL, "paciente sem respirar");
        regra("inconsciente", Prioridade.VERMELHO, CLINICO_GERAL, "paciente inconsciente");
        regra("desacordado", Prioridade.VERMELHO, CLINICO_GERAL, "paciente inconsciente");
        regra("desacordada", Prioridade.VERMELHO, CLINICO_GERAL, "paciente inconsciente");
        regra("não acorda", Prioridade.VERMELHO, CLINICO_GERAL, "paciente inconsciente");
        regra("convulsão", Prioridade.VERMELHO, CLINICO_GERAL, "crise convulsiva");
        regra("convulsionando", Prioridade.VERMELHO, CLINICO_GERAL, "crise convulsiva");
        regra("convulsionou", Prioridade.VERMELHO, CLINICO_GERAL, "crise convulsiva");
        regra("crise convulsiva", Prioridade.VERMELHO, CLINICO_GERAL, "crise convulsiva");
        regra("hemorragia", Prioridade.VERMELHO, CLINICO_GERAL, "sangramento grave");
        regra("choque anafilático", Prioridade.VERMELHO, CLINICO_GERAL, "reação alérgica grave");
        regra("garganta fechando", Prioridade.VERMELHO, CLINICO_GERAL, "reação alérgica grave");
        regra("baleado", Prioridade.VERMELHO, CLINICO_GERAL, "ferimento por arma de fogo");
        regra("baleada", Prioridade.VERMELHO, CLINICO_GERAL, "ferimento por arma de fogo");
        regra("tiro", Prioridade.VERMELHO, CLINICO_GERAL, "ferimento por arma de fogo");
        regra("esfaqueado", Prioridade.VERMELHO, CLINICO_GERAL, "ferimento por arma branca");
        regra("esfaqueada", Prioridade.VERMELHO, CLINICO_GERAL, "ferimento por arma branca");
        regra("facada", Prioridade.VERMELHO, CLINICO_GERAL, "ferimento por arma branca");
        regra("afogamento", Prioridade.VERMELHO, CLINICO_GERAL, "vítima de afogamento");
        regra("afogado", Prioridade.VERMELHO, CLINICO_GERAL, "vítima de afogamento");
        regra("atropelado", Prioridade.VERMELHO, CLINICO_GERAL, "vítima de atropelamento");
        regra("atropelada", Prioridade.VERMELHO, CLINICO_GERAL, "vítima de atropelamento");
        regra("atropelamento", Prioridade.VERMELHO, CLINICO_GERAL, "vítima de atropelamento");

        // Laranja: muito urgente.
        regra("dor no peito", Prioridade.LARANJA, CARDIOLOGIA, "dor torácica, possível causa cardíaca");
        regra("aperto no peito", Prioridade.LARANJA, CARDIOLOGIA, "dor torácica, possível causa cardíaca");
        regra("pressão no peito", Prioridade.LARANJA, CARDIOLOGIA, "dor torácica, possível causa cardíaca");
        regra("dor torácica", Prioridade.LARANJA, CARDIOLOGIA, "dor torácica, possível causa cardíaca");
        regra("infarto", Prioridade.LARANJA, CARDIOLOGIA, "suspeita de infarto");
        regra("enfarto", Prioridade.LARANJA, CARDIOLOGIA, "suspeita de infarto");
        regra("infartando", Prioridade.LARANJA, CARDIOLOGIA, "suspeita de infarto");
        regra("falta de ar", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("sem ar", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("dificuldade para respirar", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("não consegue respirar", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("não consigo respirar", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("respirando mal", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("dispneia", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("sufocando", Prioridade.LARANJA, CLINICO_GERAL, "dificuldade para respirar");
        regra("avc", Prioridade.LARANJA, CLINICO_GERAL, "suspeita de AVC");
        regra("derrame", Prioridade.LARANJA, CLINICO_GERAL, "suspeita de AVC");
        regra("boca torta", Prioridade.LARANJA, CLINICO_GERAL, "sinal de AVC");
        regra("braço dormente", Prioridade.LARANJA, CLINICO_GERAL, "sinal de AVC");
        regra("fala enrolada", Prioridade.LARANJA, CLINICO_GERAL, "sinal de AVC");
        regra("desmaio", Prioridade.LARANJA, CLINICO_GERAL, "perda de consciência");
        regra("desmaiou", Prioridade.LARANJA, CLINICO_GERAL, "perda de consciência");
        regra("desmaiando", Prioridade.LARANJA, CLINICO_GERAL, "perda de consciência");
        regra("apagou", Prioridade.LARANJA, CLINICO_GERAL, "perda de consciência");
        regra("queimadura grave", Prioridade.LARANJA, CLINICO_GERAL, "queimadura extensa");
        regra("fratura exposta", Prioridade.LARANJA, ORTOPEDIA, "fratura com osso exposto");
        regra("osso exposto", Prioridade.LARANJA, ORTOPEDIA, "fratura com osso exposto");
        regra("intoxicação", Prioridade.LARANJA, CLINICO_GERAL, "possível intoxicação");
        regra("envenenamento", Prioridade.LARANJA, CLINICO_GERAL, "possível intoxicação");
        regra("overdose", Prioridade.LARANJA, CLINICO_GERAL, "possível intoxicação");
        regra("picada de cobra", Prioridade.LARANJA, CLINICO_GERAL, "acidente com animal peçonhento");
        regra("picada de escorpião", Prioridade.LARANJA, CLINICO_GERAL, "acidente com animal peçonhento");
        regra("pancada na cabeça", Prioridade.LARANJA, CLINICO_GERAL, "trauma na cabeça");
        regra("bateu a cabeça", Prioridade.LARANJA, CLINICO_GERAL, "trauma na cabeça");
        regra("tentativa de suicídio", Prioridade.LARANJA, CLINICO_GERAL, "risco à própria vida");
        regra("sangramento vaginal", Prioridade.LARANJA, GINECOLOGIA, "sangramento ginecológico");
        regra("trabalho de parto", Prioridade.LARANJA, GINECOLOGIA, "gestante em trabalho de parto");
        regra("bolsa estourou", Prioridade.LARANJA, GINECOLOGIA, "gestante em trabalho de parto");
        regra("contração", Prioridade.LARANJA, GINECOLOGIA, "gestante com contrações");

        // Amarelo: urgente.
        regra("febre alta", Prioridade.AMARELO, CLINICO_GERAL, "febre alta");
        regra("fratura", Prioridade.AMARELO, ORTOPEDIA, "suspeita de fratura");
        regra("fraturou", Prioridade.AMARELO, ORTOPEDIA, "suspeita de fratura");
        regra("quebrou", Prioridade.AMARELO, ORTOPEDIA, "suspeita de fratura");
        regra("osso quebrado", Prioridade.AMARELO, ORTOPEDIA, "suspeita de fratura");
        regra("luxação", Prioridade.AMARELO, ORTOPEDIA, "suspeita de luxação");
        regra("deslocou", Prioridade.AMARELO, ORTOPEDIA, "suspeita de luxação");
        regra("queda", Prioridade.AMARELO, ORTOPEDIA, "trauma por queda");
        regra("caiu", Prioridade.AMARELO, ORTOPEDIA, "trauma por queda");
        regra("vômito", Prioridade.AMARELO, CLINICO_GERAL, "vômitos");
        regra("vomitando", Prioridade.AMARELO, CLINICO_GERAL, "vômitos");
        regra("vomitou", Prioridade.AMARELO, CLINICO_GERAL, "vômitos");
        regra("dor abdominal", Prioridade.AMARELO, CLINICO_GERAL, "dor abdominal");
        regra("dor na barriga", Prioridade.AMARELO, CLINICO_GERAL, "dor abdominal");
        regra("dor no estômago", Prioridade.AMARELO, CLINICO_GERAL, "dor abdominal");
        regra("desidratação", Prioridade.AMARELO, CLINICO_GERAL, "sinais de desidratação");
        regra("desidratado", Prioridade.AMARELO, CLINICO_GERAL, "sinais de desidratação");
        regra("asma", Prioridade.AMARELO, CLINICO_GERAL, "crise de asma");
        regra("chiado no peito", Prioridade.AMARELO, CLINICO_GERAL, "crise de asma");
        regra("pressão alta", Prioridade.AMARELO, CARDIOLOGIA, "pressão arterial elevada");
        regra("hipertensão", Prioridade.AMARELO, CARDIOLOGIA, "pressão arterial elevada");
        regra("pressão baixa", Prioridade.AMARELO, CARDIOLOGIA, "pressão arterial baixa");
        regra("palpitação", Prioridade.AMARELO, CARDIOLOGIA, "palpitações");
        regra("taquicardia", Prioridade.AMARELO, CARDIOLOGIA, "coração acelerado");
        regra("coração acelerado", Prioridade.AMARELO, CARDIOLOGIA, "coração acelerado");
        regra("arritmia", Prioridade.AMARELO, CARDIOLOGIA, "arritmia");
        regra("sangramento", Prioridade.AMARELO, CLINICO_GERAL, "sangramento");
        regra("sangrando", Prioridade.AMARELO, CLINICO_GERAL, "sangramento");
        regra("corte profundo", Prioridade.AMARELO, CLINICO_GERAL, "ferimento profundo");
        regra("mordida de cachorro", Prioridade.AMARELO, CLINICO_GERAL, "mordida de animal");
        regra("dor pélvica", Prioridade.AMARELO, GINECOLOGIA, "dor pélvica");
        regra("grávida", Prioridade.AMARELO, GINECOLOGIA, "gestante");
        regra("gestante", Prioridade.AMARELO, GINECOLOGIA, "gestante");
        regra("glicemia alta", Prioridade.AMARELO, CLINICO_GERAL, "glicemia alterada");
        regra("hipoglicemia", Prioridade.AMARELO, CLINICO_GERAL, "glicemia alterada");
        regra("confusão mental", Prioridade.AMARELO, CLINICO_GERAL, "alteração do nível de consciência");

        // Verde: pouco urgente.
        regra("febre", Prioridade.VERDE, CLINICO_GERAL, "febre");
        regra("febril", Prioridade.VERDE, CLINICO_GERAL, "febre");
        regra("dor de garganta", Prioridade.VERDE, CLINICO_GERAL, "dor de garganta");
        regra("garganta inflamada", Prioridade.VERDE, CLINICO_GERAL, "dor de garganta");
        regra("tosse", Prioridade.VERDE, CLINICO_GERAL, "tosse");
        regra("tossindo", Prioridade.VERDE, CLINICO_GERAL, "tosse");
        regra("gripe", Prioridade.VERDE, CLINICO_GERAL, "sintomas de gripe");
        regra("gripado", Prioridade.VERDE, CLINICO_GERAL, "sintomas de gripe");
        regra("gripada", Prioridade.VERDE, CLINICO_GERAL, "sintomas de gripe");
        regra("resfriado", Prioridade.VERDE, CLINICO_GERAL, "sintomas de resfriado");
        regra("coriza", Prioridade.VERDE, CLINICO_GERAL, "sintomas de resfriado");
        regra("nariz entupido", Prioridade.VERDE, CLINICO_GERAL, "sintomas de resfriado");
        regra("dor de cabeça", Prioridade.VERDE, CLINICO_GERAL, "dor de cabeça");
        regra("enxaqueca", Prioridade.VERDE, CLINICO_GERAL, "dor de cabeça");
        regra("cefaleia", Prioridade.VERDE, CLINICO_GERAL, "dor de cabeça");
        regra("tontura", Prioridade.VERDE, CLINICO_GERAL, "tontura");
        regra("tonto", Prioridade.VERDE, CLINICO_GERAL, "tontura");
        regra("tonta", Prioridade.VERDE, CLINICO_GERAL, "tontura");
        regra("enjoo", Prioridade.VERDE, CLINICO_GERAL, "náusea");
        regra("náusea", Prioridade.VERDE, CLINICO_GERAL, "náusea");
        regra("dor de ouvido", Prioridade.VERDE, CLINICO_GERAL, "dor de ouvido");
        regra("diarreia", Prioridade.VERDE, CLINICO_GERAL, "diarreia");
        regra("alergia", Prioridade.VERDE, CLINICO_GERAL, "reação alérgica leve");
        regra("coceira", Prioridade.VERDE, CLINICO_GERAL, "reação alérgica leve");
        regra("manchas na pele", Prioridade.VERDE, CLINICO_GERAL, "lesão de pele");
        regra("corte", Prioridade.VERDE, CLINICO_GERAL, "ferimento leve");
        regra("ardência ao urinar", Prioridade.VERDE, CLINICO_GERAL, "possível infecção urinária");
        regra("infecção urinária", Prioridade.VERDE, CLINICO_GERAL, "possível infecção urinária");
        regra("torção", Prioridade.VERDE, ORTOPEDIA, "torção");
        regra("torceu", Prioridade.VERDE, ORTOPEDIA, "torção");
        regra("torci", Prioridade.VERDE, ORTOPEDIA, "torção");
        regra("entorse", Prioridade.VERDE, ORTOPEDIA, "torção");
        regra("dor nas costas", Prioridade.VERDE, ORTOPEDIA, "dor nas costas");
        regra("lombar", Prioridade.VERDE, ORTOPEDIA, "dor nas costas");
        regra("dor no joelho", Prioridade.VERDE, ORTOPEDIA, "dor articular");
        regra("dor no ombro", Prioridade.VERDE, ORTOPEDIA, "dor articular");
        regra("dor de dente", Prioridade.VERDE, ODONTOLOGIA, "dor de dente");
        regra("dente quebrado", Prioridade.VERDE, ODONTOLOGIA, "dente quebrado");
        regra("dente", Prioridade.VERDE, ODONTOLOGIA, "queixa dentária");
        regra("gengiva", Prioridade.VERDE, ODONTOLOGIA, "queixa dentária");
        regra("cólica menstrual", Prioridade.VERDE, GINECOLOGIA, "cólica menstrual");
        regra("corrimento", Prioridade.VERDE, GINECOLOGIA, "queixa ginecológica");
        regra("atraso menstrual", Prioridade.VERDE, GINECOLOGIA, "queixa ginecológica");

        // Azul: não urgente.
        regra("receita", Prioridade.AZUL, CLINICO_GERAL, "renovação de receita");
        regra("atestado", Prioridade.AZUL, CLINICO_GERAL, "pedido de atestado");
        regra("curativo", Prioridade.AZUL, CLINICO_GERAL, "troca de curativo");
        regra("retorno", Prioridade.AZUL, CLINICO_GERAL, "consulta de retorno");
        regra("resultado de exame", Prioridade.AZUL, CLINICO_GERAL, "mostrar resultado de exame");
        regra("vacina", Prioridade.AZUL, CLINICO_GERAL, "vacinação");
        regra("tirar pontos", Prioridade.AZUL, CLINICO_GERAL, "retirada de pontos");
        regra("aferir pressão", Prioridade.AZUL, CARDIOLOGIA, "medir a pressão");
        regra("medir pressão", Prioridade.AZUL, CARDIOLOGIA, "medir a pressão");
        regra("limpeza", Prioridade.AZUL, ODONTOLOGIA, "limpeza dentária");
    }

    /** Põe a regra no HashMap com a chave normalizada pelo mesmo caminho da queixa. */
    private void regra(String termo, Prioridade prioridade, String especialidade, String motivo) {
        Analise analise = analisar(termo);
        List<String> palavras = new ArrayList<>();
        for (Palavra p : analise.palavras()) palavras.add(p.texto());

        if (palavras.isEmpty() || palavras.size() > MAX_PALAVRAS || !analise.frasesIntensas().isEmpty()) {
            throw new IllegalArgumentException("Palavra-chave deve ter de 1 a 3 palavras úteis: " + termo);
        }

        String chave = String.join(" ", palavras);
        if (regras.put(chave, new Regra(termo, prioridade, especialidade, motivo)) != null) {
            throw new IllegalArgumentException("Palavra-chave repetida depois de normalizar: " + termo);
        }
    }

    /** Quantas palavras-chave existem no HashMap. */
    public int quantidadeRegras() {
        return regras.size();
    }

    /** Minúsculas e sem acento: "Convulsão" → "convulsao". */
    static String normalizar(String texto) {
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toLowerCase(Locale.ROOT);
    }

    /**
     * Plural para singular, por regras simples do português:
     * "convulsoes" → "convulsao", "dores" → "dor", "virais" → "viral", "vomitos" → "vomito".
     * Palavras de até 3 letras ficam como estão ("tos", "avc").
     */
    static String singular(String palavra) {
        if (palavra.length() <= 3) return palavra;
        if (palavra.endsWith("oes") || palavra.endsWith("aes")) return palavra.substring(0, palavra.length() - 3) + "ao";
        if (palavra.endsWith("ais")) return palavra.substring(0, palavra.length() - 2) + "l";
        if (palavra.endsWith("eis")) return palavra.substring(0, palavra.length() - 2) + "l";
        if (palavra.endsWith("ores")) return palavra.substring(0, palavra.length() - 2);
        if (palavra.endsWith("ns")) return palavra.substring(0, palavra.length() - 2) + "m";
        if (palavra.endsWith("s") && !palavra.endsWith("ss")) return palavra.substring(0, palavra.length() - 1);
        return palavra;
    }

    /** Lista as palavras úteis do texto, separadas em frases, marcando negação e intensidade. */
    private static Analise analisar(String texto) {
        List<Palavra> lista = new ArrayList<>();
        Set<Integer> intensas = new HashSet<>();
        int frase = 0;
        boolean negando = false;

        Matcher m = TOKEN.matcher(normalizar(texto));
        while (m.find()) {
            String token = m.group();

            if (!Character.isLetterOrDigit(token.charAt(0)) || QUEBRA.contains(token)) {
                frase++;          // pontuação ou "mas"/"com": nova frase
                negando = false;
                continue;
            }

            if (INTENSIDADE.contains(token)) {
                intensas.add(frase);
                continue;
            }

            if (LIGACAO.contains(token)) continue;

            boolean negadora = NEGACAO.contains(token);
            lista.add(new Palavra(singular(token), frase, negando, negadora));
            if (negadora) negando = true;
        }

        return new Analise(lista, intensas);
    }

    /**
     * Sugere cor e especialidade para a queixa.
     *
     * @param queixa texto livre da recepção
     * @param idade  idade em anos, ou null se não foi informada (sem ajuste pela idade)
     * @throws IllegalArgumentException queixa vazia ou idade fora de 0 a 130
     */
    public Resultado recomendar(String queixa, Integer idade) {
        return recomendar(queixa, idade, SinaisVitais.NENHUM);
    }

    /**
     * Igual ao anterior, considerando também os sinais vitais (null = nenhum medido).
     * Um sinal alterado só sobe a cor, nunca desce.
     */
    public Resultado recomendar(String queixa, Integer idade, SinaisVitais sinais) {
        if (queixa == null || queixa.isBlank()) {
            throw new IllegalArgumentException("Informe a queixa.");
        }

        if (idade != null && (idade < 0 || idade > 130)) {
            throw new IllegalArgumentException("A idade deve estar entre 0 e 130.");
        }

        Analise analise = analisar(queixa);
        List<Palavra> palavras = analise.palavras();
        int k = palavras.size();
        int consultas = 0;
        Regra melhor = null;
        int fraseDaMelhor = -1;
        Set<String> encontradas = new LinkedHashSet<>(); // sem repetir, na ordem em que apareceram
        Set<String> negadas = new LinkedHashSet<>();

        for (int i = 0; i < k; i++) {
            Palavra inicio = palavras.get(i);
            StringBuilder chave = new StringBuilder();

            // Palavra, bigrama e trigrama que começam na posição i, sem atravessar frases.
            for (int n = 1; n <= MAX_PALAVRAS && i + n <= k; n++) {
                Palavra atual = palavras.get(i + n - 1);
                if (atual.frase() != inicio.frase()) break;
                if (n > 1) chave.append(' ');
                chave.append(atual.texto());

                consultas++;
                Regra regra = regras.get(chave.toString()); // O(1) em média
                if (regra == null) continue;

                // Chave que começa com a própria negação ("não respira", "sem ar") nunca é negada.
                if (inicio.negada() && !inicio.negadora()) {
                    negadas.add(regra.termo());
                    continue;
                }

                encontradas.add(regra.termo());
                // "<" e não "<=": no empate fica a primeira encontrada.
                if (melhor == null || regra.prioridade().getNivel() < melhor.prioridade().getNivel()) {
                    melhor = regra;
                    fraseDaMelhor = inicio.frase();
                }
            }
        }
        negadas.removeAll(encontradas);

        // Justificativa: motivo da palavra-chave, depois a cor e a especialidade finais (uma vez só),
        // depois os ajustes (intensidade, idade) e as negações.
        Prioridade prioridade;
        String especialidade;
        String motivo;
        List<String> ajustes = new ArrayList<>();

        if (melhor == null) {
            prioridade = Prioridade.VERDE;
            especialidade = CLINICO_GERAL;
            motivo = "Nenhuma palavra-chave reconhecida na queixa: a enfermagem deve avaliar o paciente.";
        } else {
            prioridade = melhor.prioridade();
            especialidade = melhor.especialidade();
            motivo = "Palavra-chave \"" + melhor.termo() + "\": " + melhor.motivo() + ".";

            // "dor forte", "muito vômito": sobe um nível, mas a intensidade sozinha não chega ao Vermelho.
            if (analise.frasesIntensas().contains(fraseDaMelhor) && prioridade.getNivel() >= Prioridade.AMARELO.getNivel()) {
                prioridade = Prioridade.porNivel(prioridade.getNivel() - 1);
            }
        }

        if (idade != null) {
            // Bebês e idosos sobem um nível (Amarelo, Verde ou Azul). Laranja e Vermelho ficam como estão.
            boolean faixaDeRisco = idade < 2 || idade >= 75;
            if (faixaDeRisco && prioridade.getNivel() >= Prioridade.AMARELO.getNivel()) {
                prioridade = Prioridade.porNivel(prioridade.getNivel() - 1);
                ajustes.add("Cor elevada em um nível pela idade (" + (idade < 2 ? "menos de 2 anos" : "75 anos ou mais") + ").");
            }

            if (idade <= IDADE_PEDIATRIA && especialidade.equals(CLINICO_GERAL)) {
                especialidade = PEDIATRIA;
                ajustes.add(PEDIATRIA + " porque o paciente tem até " + IDADE_PEDIATRIA + " anos.");
            }
        }

        if (sinais != null) {
            for (SinaisVitais.Alerta alerta : sinais.alertas()) {
                if (prioridade.getNivel() > alerta.minima().getNivel()) {
                    prioridade = alerta.minima();
                    ajustes.add("Cor elevada para " + prioridade.getDescricao() + " pelos sinais vitais: "
                            + alerta.motivo() + ".");
                }
            }
        }

        StringBuilder justificativa = new StringBuilder(motivo)
                .append(" Recomendação: ").append(prioridade.getDescricao()).append(", ").append(especialidade).append('.');
        for (String ajuste : ajustes) justificativa.append(' ').append(ajuste);

        if (!negadas.isEmpty()) {
            justificativa.append(" Ignorado por negação: ").append(String.join(", ", negadas)).append('.');
        }

        return new Resultado(prioridade, especialidade, justificativa.toString(), new ArrayList<>(encontradas),
                new ArrayList<>(negadas), consultas);
    }
}
