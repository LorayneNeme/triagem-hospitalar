# Sistema de Triagem Hospitalar — Backend

Backend em Java da A3 de Estrutura de Dados. Segue o mesmo caminho do site: o paciente chega,
espera a triagem na ordem de chegada, recebe uma cor e passa para a fila de atendimento, ordenada
pela classificação de risco e, no empate, pela ordem de chegada.

```
Recepção ──► Fila de triagem ──► Classificação ──► Fila de atendimento ──► Médico ──► Fim da consulta
(sem cor)    FIFO (ArrayDeque)   (cor, sala...)    cor + ordem de chegada
```

| Status | Quando |
|---|---|
| Aguardando triagem | cadastrado, ainda sem cor |
| Aguardando atendimento | classificado, na fila de atendimento |
| Em atendimento | chamado pelo médico |
| Atendido | o médico finalizou a consulta (continua contando como atendido nas estatísticas) |

Todos os dados ficam em memória, nas estruturas abaixo. Não há banco de dados: ao parar o
servidor, as filas recomeçam vazias.

## Prioridades

1. Vermelho
2. Laranja
3. Amarelo
4. Verde
5. Azul

Quanto menor o número, maior a prioridade. Com a mesma cor, quem chegou primeiro é atendido primeiro
(spec 4.3). O desempate usa a **ordem de cadastro** (`ordemChegada`), não o relógio: se o relógio do
computador for ajustado para trás, a ordem da fila não muda.

### Preferencial na triagem

A fila de triagem (antes da cor) tem duas `ArrayDeque`: **preferencial** (60 anos ou mais, marcado
sozinho; gestante, lactante e PcD, marcados no cadastro) e **comum**. A chamada alterna: até 2
preferenciais seguidos, depois 1 comum, para a fila comum não parar. Depois da classificação, vale só
a cor: um preferencial Verde não passa na frente de um Amarelo.

### Regra 1 — Reavaliação por tempo máximo (Manchester)

Cada cor tem um tempo máximo de espera, contado da classificação (`horarioTriagem`) pelo relógio do
`TriagemService`: Vermelho 0 min, Laranja 10, Amarelo 60, Verde 120, Azul 240
(`Prioridade.getTempoMaximoMinutos()`). Quem aguarda atendimento além disso fica **atrasado** (fração de
minuto conta como 1). É só um aviso: **a ordem da fila não muda**.
`listarAtrasados()` devolve os atrasados na ordem da fila (custo de `listarEmOrdem()` + O(n)).
API: `GET /api/fila-atendimento/atrasados`, campos `atrasado`/`minutosAlemDoLimite` no paciente e
`atrasados` nas estatísticas. Site: badge vermelho "Reavaliar" no dashboard. Menu: opções 8 e 9.

### Regra 2 — Sinais vitais na triagem

Campos opcionais (`SinaisVitais`): `pressaoSistolica` (40–300 mmHg), `saturacao` (50–100%),
`temperatura` (30–45 °C), `frequenciaCardiaca` (20–250 bpm), `dor` (0–10). Fora da faixa → 400.
Ficam no paciente na classificação. Na recomendação, impõem uma cor mínima (só sobem, nunca descem):

| Sinal | Cor mínima |
|---|---|
| saturação < 90 | Laranja |
| sistólica < 90 ou ≥ 180 | Laranja |
| FC > 130 ou < 40 | Laranja |
| dor ≥ 8 | Laranja |
| temperatura ≥ 39 | Amarelo |
| dor 5–7 | Amarelo |

O motivo vai para a justificativa, como o ajuste por idade. Cada sinal é uma comparação O(1).

### Regra 3 — Vermelho direto (emergência evidente)

`cadastrarEmergencia(...)` cadastra e já classifica como Vermelho, sem passar pela fila de triagem
(inserção direta na fila de atendimento). API: `"emergencia": true` no `POST /api/pacientes`.
Site: caixa "Emergência evidente" na recepção. Menu: pergunta no cadastro (opção 1).

### Regra 4 — Histórico de reclassificações

Toda alteração de prioridade registra `{anterior, nova, horario, motivo, responsavel}` numa lista no
paciente (inserção O(1)). `motivo` é obrigatório (400 se vazio); `responsavel` é opcional. No máximo
**3 reclassificações por paciente**: a 4ª dá `IllegalStateException` → 409. A versão antiga
`alterarPrioridade(codigo, nivel)` continua para o benchmark e os testes e registra "Motivo não informado".

## Estruturas utilizadas

- `ArrayDeque<Paciente>`: fila de triagem (FIFO). Cadastrar e chamar são O(1).
- `FilaAtendimento`: interface da fila de atendimento, com três implementações:
  - `FilaHeap` — `PriorityQueue` (heap binário). **É a estrutura padrão do sistema.**
  - `FilaArvore` — `TreeSet` (árvore rubro-negra).
  - `FilaListaOrdenada` — `ArrayList` mantida em ordem **decrescente** (base de comparação).
- `LinkedHashMap<Integer, Paciente>`: localiza qualquer paciente, em qualquer etapa, pelo código.
- `PacienteComparator`: compara a prioridade e depois a ordem de chegada.
- `HashMap<String, Regra>`: palavras-chave da queixa para sugerir cor e especialidade (`RecomendacaoTriagem`).

O código do paciente é gerado no cadastro: `P001`, `P002`... A busca aceita `P025`, `p25` ou `25`.

### Complexidade por estrutura

| Operação | Heap (`PriorityQueue`) | Árvore (`TreeSet`) | Lista ordenada (`ArrayList`) |
|---|---|---|---|
| Inserir paciente | O(log n) | O(log n) | O(n) |
| Consultar próximo | O(1) | O(log n) | O(1) |
| Chamar próximo | O(log n) | O(log n) | O(1) |
| Alterar prioridade (remover + reinserir) | O(n) | O(log n) | O(n) |
| Listar a fila em ordem | O(n log n) | O(n) | O(n) |
| Buscar por código percorrendo a fila (`buscarPorCodigo`) | O(n) | O(n) | O(n) |
| Buscar por código no `LinkedHashMap` (usado pelo sistema) | O(1) | O(1) | O(1) |

As três filas são ordenadas por prioridade, não por código. Por isso achar um paciente pelo código
dentro delas é O(n). O sistema usa um `LinkedHashMap` ao lado da fila, e o benchmark mede as duas
buscas para mostrar a diferença (spec 4.7).

Na lista ordenada, o próximo paciente fica no **fim** do `ArrayList`, então chamá-lo é um
`remove(size - 1)` sem deslocar nada. O custo O(n) fica na inserção: um paciente novo de uma cor que
já está na fila entra perto do início da lista e desloca todos os outros. Isso aparece no cenário
`MESMA_PRIORIDADE`, em que todo paciente novo vai para o início.

## Funcionalidades (menu)

1. Cadastrar paciente (nome, idade, telefone, endereço, queixa). O código é gerado.
2. Ver a fila de triagem.
3. Classificar: Enter chama o próximo da triagem, ou digite um código. Define cor, especialidade, sala e observação.
4. Consultar o próximo da fila de atendimento.
5. Chamar o próximo. O status passa para "Em atendimento" e o menu mostra chegada, atendimento e tempo de espera (spec 4.8).
6. Buscar paciente pelo código. Mostra a etapa, a posição na fila ou os horários.
7. Alterar prioridade. Mostra a prioridade atual, depois "anterior → nova" e a nova posição (spec 4.5).
8. Ver a fila de atendimento em ordem.
9. Estatísticas: total, aguardando triagem, aguardando atendimento, atendidos, quantidade por cor, tempo médio e maior tempo de espera. Mostra também o desempenho da fila (spec 4.9): operações feitas, tempo de execução e pacientes processados por segundo.
10. Teste de desempenho: gera n pacientes (100 a 1.000.000) e mede as três estruturas na hora, sem mexer nos pacientes do sistema. Mostra inserção, remoção, ciclo, pacientes por segundo e alteração.
0. Sair.

## Como executar o menu

Só com o JDK (17 ou mais recente):

```bash
javac -d out src/main/java/br/com/triagem/*.java
java -cp out br.com.triagem.Main
```

## Como rodar os testes

Não precisa instalar o Maven: o wrapper baixa sozinho na primeira execução.

```bash
./mvnw test        # Linux/Mac
mvnw.cmd test      # Windows
```

## API HTTP e site

`ApiServidor` expõe o `TriagemService` para o site e também serve o próprio site (`html/`, `css/`,
`js/`) no mesmo endereço. Usa o servidor HTTP que já vem no JDK (`com.sun.net.httpserver`) e um
leitor/escritor de JSON próprio (`Json`): nenhuma dependência além do JDK (o JUnit é só para os testes).

```bash
./mvnw package -DskipTests                      # gera target/triagem-hospitalar.jar
java -jar target/triagem-hospitalar.jar         # porta 8080, site em http://localhost:8080/
java -jar target/triagem-hospitalar.jar 9000    # outra porta

# Só com o JDK, sem Maven:
javac -d out src/main/java/br/com/triagem/*.java
java -cp out br.com.triagem.ApiServidor
```

| Variável de ambiente | Padrão | Para quê |
|---|---|---|
| `PORT` | `8080` | porta (o argumento da linha de comando tem preferência). O servidor escuta em `0.0.0.0` |
| `SITE_DIR` | `..` (ou `.`), a pasta que tiver `html/index.html` | pasta com `html/`, `css/` e `js/` |
| `FILA_ESTRUTURA` | `heap` | estrutura da fila de atendimento: `heap` (`PriorityQueue`), `arvore` (`TreeSet`) ou `lista` (`ArrayList` ordenada) |

- Os dados ficam em memória. Ao parar o servidor, tudo é perdido.
- CORS liberado (`Access-Control-Allow-Origin: *`). O site pode ser aberto de outro endereço, inclusive pelo Live Server.
- Respostas em JSON UTF-8. Erros vêm como `{"erro": "mensagem"}`.

### Site servido pelo backend

- `/` redireciona (302) para `/html/index.html`.
- Só as pastas `html/`, `css/` e `js/` são servidas, com o `Content-Type` certo (`text/html`, `text/css`, `text/javascript`, imagens, fontes...).
  Os caminhos relativos dos HTML (`../css/style.css`, `../js/script.js`) continuam funcionando.
- Proteção contra *path traversal* (pedir um arquivo fora da pasta com `..`): caminhos com `..`, `\`,
  `%2e%2e` ou que saiam da pasta (inclusive por link simbólico) dão 404. `/backend/pom.xml` também dá 404.
- Só `GET` e `HEAD`; outros métodos dão 405.

### Rotas

| Método | Rota | Corpo | Resposta |
|---|---|---|---|
| POST | `/api/pacientes` | `nome`, `idade`, `telefone`, `endereco`, `queixa`, `preferencial`, `emergencia` (true = Vermelho direto) | 201 + paciente (`Location: /api/pacientes/P001`) |
| GET | `/api/pacientes` | — | todos os pacientes do dia, em ordem de cadastro |
| GET | `/api/pacientes/{codigo}` | — | paciente |
| DELETE | `/api/pacientes/{codigo}` | — | paciente removido (quem ainda não foi chamado pelo médico: desistiu ou cadastro errado); 409 se já está "Em atendimento" ou "Atendido" |
| GET | `/api/fila-triagem` | — | fila de triagem, em ordem de chegada |
| POST | `/api/fila-triagem/chamar` | — | primeiro da triagem (sai da fila e vai para o painel), ou 204 se vazia |
| POST | `/api/pacientes/{codigo}/classificacao` | `prioridade`, `especialidade`, `sala`, `observacao`; opcionais: `pressaoSistolica`, `saturacao`, `temperatura`, `frequenciaCardiaca`, `dor` | paciente, já na fila de atendimento |
| GET | `/api/fila-atendimento` | — | fila de atendimento, na ordem de chamada |
| GET | `/api/fila-atendimento/atrasados` | — | pacientes acima do tempo máximo da cor, na ordem da fila |
| GET | `/api/fila-atendimento/proximo` | — | próximo, sem tirar da fila, ou 204 se vazia |
| POST | `/api/fila-atendimento/chamar` | — | paciente chamado ("Em atendimento", vai para o painel), ou 204 se vazia |
| POST | `/api/pacientes/{codigo}/finalizacao` | — | paciente com status "Atendido" |
| PUT | `/api/pacientes/{codigo}/prioridade` | `prioridade`, `motivo` (obrigatório), `responsavel` | paciente com a nova posição; 400 sem motivo, 409 depois de 3 reclassificações |
| GET | `/api/estatisticas` | — | totais, quantidade por cor, tempos de espera e desempenho da fila |
| GET | `/api/painel` | — | última chamada e as 5 anteriores (a TV consulta a cada ~2 s) |
| POST | `/api/painel/rechamar` | — | repete a última chamada, ou 204 se ninguém foi chamado |
| POST | `/api/novo-dia` | opcional: `{"data": "2026-11-28"}` | resumo do dia encerrado |
| GET | `/api/historico` | — | resumos dos dias encerrados, em ordem de data |
| GET | `/api/saude` | — | `{"status": "ok", ...}`: usada pelo *health check* da hospedagem |
| GET | `/api/recomendacao?queixa=...&idade=...` | — | cor e especialidade sugeridas pela queixa (ver "Recomendação pela queixa"); `idade` e os sinais vitais (`saturacao`, `pressaoSistolica`, `temperatura`, `frequenciaCardiaca`, `dor`) são opcionais |

- `{codigo}` aceita `P001`, `p1` ou `1`.
- `idade` aceita número ou texto (`30` ou `"30"`), como vem de um `<input>`.
- `prioridade` aceita o nome da cor (`"Laranja"`, sem diferenciar maiúsculas) ou o nível (`2` ou `"2"`).
- `especialidade` e `sala` são texto livre, como a enfermagem escolheu nos selects do site.

Códigos de erro:

| Código | Quando |
|---|---|
| 400 | JSON inválido, campo obrigatório faltando, idade fora de 0–130, código, prioridade ou data inválidos, recomendação sem `queixa` |
| 404 | paciente ou rota inexistente |
| 405 | método errado para a rota (ex.: `DELETE /api/pacientes`) |
| 409 | classificar duas vezes, alterar a prioridade de quem não está na fila de atendimento, finalizar quem não está "Em atendimento", remover quem já foi chamado pelo médico |

### Remover paciente

`DELETE /api/pacientes/P003` retira quem ainda está "Aguardando triagem" (desistiu, cadastro
errado...), esteja na fila de triagem ou já chamado para a triagem e sem cor. O paciente sai da
`ArrayDeque` e do `LinkedHashMap`: some de `GET /api/pacientes`, da busca e das estatísticas.
Tirar da `ArrayDeque` com `remove(Object)` é O(n) (percorre a fila até achá-lo); tirar do
`LinkedHashMap` é O(1). O painel da TV não muda e o código não é reaproveitado.

### Recomendação pela queixa

`RecomendacaoTriagem` sugere cor e especialidade a partir da queixa. **É só uma sugestão: quem
decide a classificação é a enfermagem.**

- Estrutura: `HashMap<String, Regra>` com cerca de 60 palavras-chave (inspiradas no protocolo de
  Manchester). A chave é normalizada (minúscula e sem acento, com `java.text.Normalizer`); a `Regra`
  guarda a cor, a especialidade (os mesmos textos do select do `triagem.html`) e um motivo curto.
  Termos de 2 ou 3 palavras ("falta de ar", "dor no peito") ficam no mesmo `HashMap`.
- Algoritmo: normaliza a queixa e quebra em k palavras. Para cada posição, consulta a palavra, o
  bigrama e o trigrama que começam nela: até 3k consultas O(1) em média, ou seja, **O(k)**. Fica a
  regra de maior prioridade (menor nível); no empate, a primeira encontrada. Comparar a queixa com
  uma lista de m regras custaria O(k · m).
- Idade: menos de 2 anos ou 75 ou mais sobe um nível quando a cor é Amarelo, Verde ou Azul. Até 12
  anos, "Clínico Geral" vira "Pediatria".
- Sem nenhuma palavra-chave: Verde, "Clínico Geral", e a justificativa pede a avaliação da enfermagem.
- A busca é por palavra exata: plural ou outra forma do verbo ("vômitos") e negação ("sem febre")
  não são tratados.

`GET /api/recomendacao?queixa=dor%20no%20peito%20e%20tosse&idade=80`:

```json
{
  "cor": "Laranja",
  "nivelPrioridade": 2,
  "especialidade": "Cardiologia",
  "justificativa": "Palavra-chave \"dor no peito\": dor torácica, possível causa cardíaca. Sugestão Laranja, Cardiologia.",
  "palavrasEncontradas": ["dor no peito", "tosse"],
  "consultas": 12
}
```

`consultas` é quantas buscas foram feitas no `HashMap`. Sem `queixa` (ou só com espaços): 400.

### Paciente em JSON

```json
{
  "codigo": "P001",
  "nome": "Ana",
  "idade": 30,
  "telefone": "11 99999-0000",
  "endereco": "Rua A, 10",
  "queixa": "Febre",
  "prioridade": "Laranja",
  "nivelPrioridade": 2,
  "especialidade": "Clínico Geral",
  "sala": "Sala 02",
  "observacao": "",
  "status": "Aguardando atendimento",
  "horarioChegada": "2026-11-09T13:20:00",
  "horarioChamadaTriagem": "2026-11-09T13:30:00",
  "horarioTriagem": "2026-11-09T13:35:00",
  "horarioAtendimento": null,
  "horarioFinalizacao": null,
  "tempoEsperaMinutos": null,
  "posicao": 1,
  "tempoMaximoMinutos": 10,
  "atrasado": false,
  "minutosAlemDoLimite": 0,
  "sinaisVitais": {"pressaoSistolica": 120, "saturacao": 97, "temperatura": 37.8, "frequenciaCardiaca": null, "dor": 3},
  "reclassificacoes": [
    {"anterior": "Verde", "nova": "Laranja", "horario": "2026-11-09T13:40:00", "motivo": "Dor piorou", "responsavel": "Enf. Rita"}
  ]
}
```

- `prioridade` e `nivelPrioridade` são `null` até a classificação.
- `horarioChamadaTriagem` é quando o paciente foi chamado no painel para a triagem; `null` se ainda não foi.
- `tempoEsperaMinutos` é a espera da chegada ao atendimento. Aparece com os status "Em atendimento" e "Atendido".
- `atrasado`/`minutosAlemDoLimite` (regra 1) só valem para quem aguarda atendimento; `tempoMaximoMinutos` é `null` sem cor.
- `sinaisVitais` traz `null` nos sinais não medidos; `reclassificacoes` é `[]` se a cor nunca foi alterada.
- `posicao` é a posição na fila em que o paciente está (triagem ou atendimento), começando em 1. É `null` para quem já foi chamado.

### Estatísticas em JSON

```json
{
  "total": 3, "aguardandoTriagem": 1, "emTriagem": 0, "aguardandoAtendimento": 1,
  "atendidos": 1, "emAtendimento": 0, "finalizados": 1,
  "porCor": { "Vermelho": 0, "Laranja": 1, "Amarelo": 1, "Verde": 0, "Azul": 0 },
  "tempoMedioEsperaSegundos": 900, "maiorTempoEsperaSegundos": 900,
  "estrutura": "Heap (PriorityQueue)", "operacoesFila": 3, "tempoExecucaoFilaMs": 0.02,
  "pacientesPorSegundo": 150000
}
```

- `atendidos`: já chamados pelo médico ("Em atendimento" + "Atendido"); é a base do tempo médio e do maior tempo de espera (spec 4.8).
- `emAtendimento` e `finalizados` separam os dois status. `emTriagem`: chamados para a triagem e ainda sem cor.
- `estrutura`, `operacoesFila`, `tempoExecucaoFilaMs` e `pacientesPorSegundo`: desempenho da fila de atendimento (spec 4.9).

### Painel da TV

`GET /api/painel`:

```json
{
  "ultima": {
    "id": 2, "codigo": "P001", "nome": "Ana", "tipo": "consulta",
    "destino": "Sala 02", "sala": "Sala 02", "prioridade": "Laranja",
    "horario": "2026-11-09T14:05:00", "rechamada": false
  },
  "anteriores": [
    { "id": 1, "codigo": "P001", "nome": "Ana", "tipo": "triagem", "destino": "Triagem",
      "sala": null, "prioridade": null, "horario": "2026-11-09T13:30:00", "rechamada": false }
  ],
  "aguardandoTriagem": 4,
  "aguardandoAtendimento": 2,
  "atualizadoEm": "2026-11-09T14:05:02"
}
```

- `ultima` é `null` se ninguém foi chamado no dia. `anteriores` traz até 5, da mais recente para a mais antiga.
- `tipo` é `"triagem"` ou `"consulta"`. Na consulta, `destino` é a sala informada na triagem, ou `"Consultório"` se ficou em branco.
- `id` cresce a cada chamada, inclusive na rechamada: a TV compara com o último `id` que mostrou para saber se toca o aviso.
- `POST /api/painel/rechamar` devolve a chamada repetida (mesmo formato, `rechamada: true`).

### Novo dia

`POST /api/novo-dia` encerra o dia no servidor. O site chama sozinho (`verificarNovoDia()` no
`script.js`) quando encontra atendidos de um dia anterior:

- quem já foi atendido ("Em atendimento" ou "Atendido") sai da lista de pacientes;
- quem aguarda triagem ou atendimento continua, no mesmo lugar da fila;
- quem foi chamado para a triagem e não foi classificado volta para a fila de triagem, na ordem de chegada;
- o painel fica vazio. O código continua a sequência (não repete `P001`).

```json
{
  "data": "2026-11-28",
  "arquivados": 2,
  "codigosArquivados": ["P001", "P002"],
  "mantidos": 3,
  "resumo": {
    "data": "2026-11-28", "total": 2,
    "queixas": { "Febre": 1, "Não informado": 1 },
    "idades": { "0-12": 0, "13-17": 0, "18-29": 0, "30-59": 2, "60+": 0 },
    "riscos": { "Vermelho": 0, "Laranja": 0, "Amarelo": 1, "Verde": 1, "Azul": 0 },
    "especialidades": { "Clínico Geral": 2 },
    "somaEsperaSegundos": 1200, "tempoMedioEsperaSegundos": 600
  }
}
```

- Sem corpo, a `data` é o dia do último atendimento (ou hoje, se ninguém foi atendido).
- `resumo` tem o formato do `criarResumoDoDia()` do site. Dois "novo dia" com a mesma data somam as contagens.
- `GET /api/historico` devolve a lista desses resumos.

### Exemplos com `fetch`

Com o site servido pelo próprio backend, a URL base é relativa: `const API = "/api"`.
Abrindo o site pelo Live Server, use `"http://localhost:8080/api"`.

```js
const API = "/api";

async function chamarApi(metodo, rota, corpo) {
  const resposta = await fetch(API + rota, {
    method: metodo,
    headers: corpo ? { "Content-Type": "application/json" } : {},
    body: corpo ? JSON.stringify(corpo) : undefined,
  });
  if (resposta.status === 204) return null;            // fila vazia
  const dados = await resposta.json();
  if (!resposta.ok) throw new Error(dados.erro);        // 400, 404, 409...
  return dados;
}

// Recepção
const paciente = await chamarApi("POST", "/pacientes", {
  nome: "Ana", idade: "30", telefone: "11 99999-0000", endereco: "Rua A, 10", queixa: "Febre",
});
console.log(paciente.codigo); // "P001"

// Triagem
const filaTriagem = await chamarApi("GET", "/fila-triagem");
const chamado = await chamarApi("POST", "/fila-triagem/chamar");
await chamarApi("POST", `/pacientes/${chamado.codigo}/classificacao`, {
  prioridade: "Laranja", especialidade: "Clínico Geral", sala: "Sala 02", observacao: "",
});

// Médico
const filaAtendimento = await chamarApi("GET", "/fila-atendimento");
const proximo = await chamarApi("GET", "/fila-atendimento/proximo");
const atendido = await chamarApi("POST", "/fila-atendimento/chamar");
await chamarApi("POST", `/pacientes/${atendido.codigo}/finalizacao`);

// Painel da TV: consulta a cada 2 s e só anuncia quando o id muda
let ultimoId = null;
setInterval(async () => {
  const painel = await chamarApi("GET", "/painel");
  if (painel.ultima && painel.ultima.id !== ultimoId) {
    ultimoId = painel.ultima.id;
    // mostrar painel.ultima.nome, painel.ultima.destino...
  }
}, 2000);

// Alterar prioridade, estatísticas e novo dia
await chamarApi("PUT", "/pacientes/P001/prioridade", { prioridade: "Vermelho" });
const estatisticas = await chamarApi("GET", "/estatisticas");
const dia = await chamarApi("POST", "/novo-dia");
```

## Publicação (Docker)

O `Dockerfile` na raiz do repositório compila o backend com Maven (Eclipse Temurin 17) e monta uma
imagem só com o JRE, o jar e as pastas `html/`, `css/` e `js/` (`SITE_DIR=/app/site`). Funciona em
qualquer hospedagem com Docker; o host define `PORT`.

```bash
docker build -t triagem .
docker run -p 8080:8080 triagem        # http://localhost:8080/
```

O `render.yaml` na raiz cria no Render um serviço web Docker no plano gratuito, com *health check*
em `/api/saude` e a fila padrão `heap` (`PriorityQueue`). No plano gratuito o serviço "dorme" depois
de 15 minutos sem acesso; como os dados ficam só em memória, ao acordar as filas começam vazias.

## Testes de desempenho

Mede as três estruturas da fila de atendimento com 100, 1.000, 10.000, 100.000 e 1.000.000 de
pacientes, em cinco cenários:

| Cenário | Cores | Ordem de inserção |
|---|---|---|
| `EQUILIBRADO` | sorteadas, 20% cada | ordem de chegada |
| `MAIORIA_AZUL` | 70% Azul, o resto sorteado | ordem de chegada |
| `MAIORIA_VERMELHO` | 70% Vermelho, o resto sorteado | ordem de chegada |
| `MESMA_PRIORIDADE` | todos Amarelo | ordem de chegada |
| `CHEGADA_ALEATORIA` | sorteadas, 20% cada | embaralhada (spec 6: "pacientes chegando aleatoriamente") |

Em `CHEGADA_ALEATORIA`, cada paciente mantém a sua ordem de chegada, mas entra na fila fora de ordem.

```bash
mvnw.cmd -q compile
java -Xms2g -Xmx2g -cp target/classes br.com.triagem.Benchmark
```

Cada combinação é medida 5 vezes (com `System.gc()` antes de cada uma) e o resultado usa a
**mediana**, para que uma pausa do coletor de lixo não distorça a curva. A memória fixa
(`-Xms2g -Xmx2g`) evita que a JVM redimensione o heap no meio da medição. A execução completa
leva alguns minutos.

A lista ordenada não é medida com 1.000.000 de pacientes: a inserção O(n) por paciente
tornaria o teste lento demais (O(n²) no total).

### Arquivo `resultados/benchmark.csv`

Pronto para abrir no Excel em português: UTF-8 com BOM, `;` como separador e vírgula decimal.

| Coluna | O que é |
|---|---|
| `estrutura`, `cenario`, `n` | o que foi medido |
| `insercao_ms` | inserir os n pacientes |
| `consulta_ns` | uma consulta do próximo (média de 1.000) |
| `remocao_ms` | chamar os n pacientes até esvaziar a fila |
| `ciclo_ms` | inserção + remoção: o caminho completo de n pacientes pela fila |
| `pacientes_por_segundo` | n ÷ ciclo: quantos pacientes a estrutura recebe e chama por segundo |
| `alteracoes` | quantas alterações de prioridade foram medidas: min(1.000, n) |
| `alteracao_us_por_op` | custo médio de UMA alteração (remover, mudar a cor, reinserir), em µs |
| `buscas` | quantas buscas por código foram medidas: min(200, n) |
| `busca_fila_us_por_op` | uma busca por código percorrendo a fila (O(n)), em µs |
| `busca_hashmap_ns` | a mesma busca no `HashMap` (O(1)), em ns |

Uma cópia do CSV da última execução, os gráficos e as tabelas ficam em
[`docs/desempenho`](../docs/desempenho).

"Pacientes por segundo" usa só inserção e remoção, que são feitas n vezes. A alteração de prioridade
é feita um número fixo de vezes, por isso aparece à parte, como custo por operação.

A consulta soma os códigos numa variável local e grava o total uma vez só, no fim. Assim o tempo
medido é o do `consultarPrimeiro`, não o da escrita na variável `volatile`.

## Pendências

Pontos levantados na revisão do código. Todos resolvidos.

### Regra de negócio

- [x] **Desempate dependia do relógio.** O `PacienteComparator` agora compara a prioridade e depois
  só a `ordemChegada`.

### Testes de desempenho

- [x] **Cenário "pacientes chegando aleatoriamente"** (spec 6): `CHEGADA_ALEATORIA`.
- [x] **Lista ordenada: chamar o próximo custava O(n)** (`remove(0)`). A lista agora fica em ordem
  decrescente e o próximo sai do fim, em O(1).
- [x] **Tempo de consulta pouco confiável.** A soma fica numa variável local e o `volatile` é gravado uma vez.
- [x] **"Pacientes por segundo" misturava operações.** Agora é n ÷ (inserção + remoção). A alteração
  aparece à parte, em µs por operação.
- [x] **CSV no Excel em português:** UTF-8 com BOM, `;` e vírgula decimal.

### Menu do terminal

- [x] A busca aceita o código como é exibido (`P025`).
- [x] Chamar e buscar mostram chegada, atendimento e tempo de espera (spec 4.8).
- [x] Alterar prioridade mostra a prioridade atual antes da nova (spec 4.5).

### Integração com o site

- [x] **Fila de triagem no backend.** Cadastro sem cor numa FIFO (`ArrayDeque`), `chamarParaTriagem()`
  e `classificar()`, que define a cor e insere na `FilaAtendimento`.
- [x] **Critério de desempate.** O grupo escolheu a **hora de chegada** (spec 4.3), via `ordemChegada`.
  O site mostra a ordem que vem do backend (`GET /api/fila-atendimento`), sem reordenar.
- [x] **Dados do paciente.** Telefone, endereço, queixa, especialidade, sala, observação e horário da triagem.
- [x] **Status.** Os três do site: "Aguardando triagem", "Aguardando atendimento", "Em atendimento",
  e mais "Atendido", quando o médico finaliza a consulta (`POST /api/pacientes/{codigo}/finalizacao`).
- [x] **Código do paciente.** Gerado pelo backend em sequência (`P001`, `P002`...), sem repetição.
- [x] **Painel da TV e novo dia no backend.** `GET /api/painel`, `POST /api/painel/rechamar` e `POST /api/novo-dia`.
- [x] **Site e API no mesmo servidor.** O `ApiServidor` serve `html/`, `css/` e `js/`; `Dockerfile` e `render.yaml` na raiz.
- [x] **Ligar os dois.** O `script.js` usa a API (`fetch` em `/api`) para cadastro, filas, chamadas,
  classificação, alteração de prioridade, finalização, estatísticas, histórico e novo dia. O
  `localStorage` guarda só uma preferência local (o tipo de chamada escolhido no painel). O painel da
  TV consulta `GET /api/painel` a cada 2 s; a fila de triagem e o dashboard atualizam a cada 4 s; o
  indicador `#statusServidor` usa `GET /api/saude`.

## Testes manuais (2026-11-09)

A API e o site foram testados localmente:

- API na porta 8080: cerca de 70 requisições, com `curl` e um script Node (`fetch`).
- Site num servidor estático (`python -m http.server 5500` na pasta `repo/`): testado no navegador, clicando nas telas e lendo o `localStorage`.
- Uma revisão do `script.js` apontou quais casos testar.

Legenda: ✅ passou · ❌ bug · ⚠️ ponto de atenção (não quebra, mas vale saber).

### API: o que passou

| Área | Casos testados | Resultado |
|---|---|---|
| Filas vazias | `GET` das filas devolve `[]`; chamar triagem, chamar atendimento e próximo devolvem 204 | ✅ |
| Cadastro | `idade` como número ou texto (`"45"`, `" 30 "`); acentos e emoji em UTF-8; campos extras (`codigo`, `prioridade`) ignorados | ✅ |
| Validação | nome vazio, só com espaços ou ausente; idade -1, 131, 30.7, `"abc"`, `null`, `true` ou número gigante; JSON inválido, vazio, array, `NaN` ou com lixo depois do fim → 400 com mensagem clara | ✅ |
| Classificação | cor com maiúsculas ou espaços (`"VERMELHO"`, `" laranja "`) aceita; nível 0, 6 ou 2.5, cor `"roxo"` ou prioridade ausente → 400; classificar duas vezes → 409; código inexistente → 404 | ✅ |
| Ordem da fila | Vermelho → Laranja → Amarelo → Verde; dois Amarelos saem na ordem de chegada | ✅ |
| Alterar prioridade | Verde → Vermelho passa à frente do Vermelho que chegou depois; trocar pela mesma cor mantém o lugar; paciente na triagem ou já em atendimento → 409 | ✅ |
| Busca por código | `P001`, `p1`, `1`, `001`, `P0001` e com espaços em volta → P001; `P`, `PX1`, `-1`, `0` ou `P000` → 400 | ✅ |
| Rotas | `DELETE` e `PATCH` → 405; rota inexistente, `/api` e `/api/` → 404; barra no fim e query string aceitas | ✅ |
| CORS | preflight `OPTIONS` → 204 com `Access-Control-Allow-Origin: *`; respostas de erro também trazem o cabeçalho | ✅ |
| Concorrência | 200 cadastros em paralelo → 200 códigos únicos (P014 a P213), nenhum perdido | ✅ |

### API: o que foi descoberto

| # | Sev. | Achado | Como reproduzir |
|---|---|---|---|
| A1 | ❌ média | **Paciente chamado para a triagem fica "no limbo".** `chamarParaTriagem()` tira o paciente da fila, mas o status continua "Aguardando triagem". Não existe um estado "Em triagem". O paciente some de `GET /fila-triagem` e só aparece em `GET /pacientes`. Se a tela recarregar antes da classificação, ninguém mais o vê. As estatísticas deixam de bater com a fila: `aguardandoTriagem` dava 208, a fila tinha 207. | `POST /fila-triagem/chamar` e depois compare `GET /fila-triagem` com `GET /estatisticas`. **Atenuado:** o paciente agora tem `horarioChamadaTriagem`, as estatísticas mostram `emTriagem` e o "novo dia" devolve quem não foi classificado para a fila de triagem. |
| A2 | ❌ baixa | **JSON muito aninhado derruba a conexão sem resposta.** O leitor é recursivo. Com cerca de 2.000 níveis, lança `StackOverflowError`. Como isso é um `Error`, não cai no `catch (RuntimeException)`. O servidor continua no ar, mas o cliente recebe "conexão fechada" em vez de 400. Com 1.000 níveis ainda responde 400. | `POST /pacientes` com `"[".repeat(2000) + "]".repeat(2000)`. |
| A3 | ❌ baixa | **Campos de texto aceitam qualquer tipo.** `{"nome": {"a": 1}}` vira o nome `"{a=1}"` (o `toString()` do `Map`). `{"nome": 123}` vira `"123"`. O certo seria 400. | `POST /pacientes` com `{"nome":{"a":1},"idade":1}`. |
| A4 | ⚠️ | **Sem limite de tamanho do corpo.** Um nome de 5 MB foi aceito e ficou na memória. Para uso local, não é grave. | `POST /pacientes` com nome de 5.000.000 caracteres. |
| A5 | ⚠️ | Corpo que começa com BOM (`﻿`) → 400 "valor inesperado". Navegadores não mandam BOM; o site não é afetado. | — |
| A6 | ⚠️ | `idade: 1e1` → 400 com a mensagem "deve ser um número inteiro: 10.0". O valor é inteiro; só a notação científica é recusada. | — |
| A7 | ⚠️ | `OPTIONS` responde 204 até em rota inexistente. É inofensivo: o pedido real recebe 404. | — |

Comportamento intencional, não é bug: dá para classificar um paciente que ainda está na fila de
triagem sem chamá-lo antes. O motivo é que o site deixa iniciar a triagem de qualquer paciente da lista.

### Site: o que foi descoberto

Na época deste teste, o site ainda não usava a API: tudo ficava no `localStorage`. Os itens abaixo estavam no `js/script.js` e nos HTML.
Hoje o site usa a API (ver "O que a API já resolve", abaixo).
Os bugs abaixo foram corrigidos no `js/script.js` e nos HTML, sem mudar o visual. A coluna "Confirmado" diz como cada item foi
verificado: "navegador" = reproduzido no navegador; "código" = confirmado lendo o código.

| # | Sev. | Achado | Onde | Confirmado |
|---|---|---|---|---|
| S1 | ✅ alta | **Um clique em "Chamar próximo" (modo consulta) chama 2 pacientes.** O botão tem dois *listeners* (funções ligadas ao clique): um no `script.js` e outro no `<script>` do próprio HTML. Cada um tira um paciente da fila. Com 2 Amarelos na fila, um clique deixou os 2 "Em atendimento", e a tela mostrou só um. `#btnTriagem`, `#btnConsulta` e `#btnRechamar` também têm listener duplicado. Corrigido: o `<script>` do `painel-paciente.html` foi removido e cada botão ficou só com o listener do `script.js`. | `script.js:2165` e `painel-paciente.html:380` | navegador |
| S2 | ✅ alta | **A virada do dia apaga todos os pacientes, inclusive os que aguardam.** `verificarNovoDia()` zera `pacientes` sem olhar o status. Quem chegou às 23:50 some à meia-noite. A fila de triagem desenha a lista antes da limpeza: a tela mostrou 1 paciente com o storage já zerado, e "Iniciar triagem" falha. Corrigido: a virada do dia arquiva no histórico só quem está "Em atendimento", mantém quem aguarda e roda antes de qualquer lista ser desenhada. | `script.js:1197-1200`, `:623` e `:1215` | navegador |
| S3 | ✅ alta | **O código do paciente pode repetir.** `"A" + Math.floor(100 + Math.random()*900)` só gera 900 códigos e não confere duplicata. Com 36 pacientes, a chance de colisão já chega a cerca de 50%. Remover apaga os dois pacientes, classificar pega o primeiro e chamar pode marcar o paciente errado. Corrigido: o código vem de um contador sequencial no `localStorage` (`contadorCodigo`), que pula códigos já usados. | `script.js:19-20` | código |
| S4 | ✅ média | **XSS: nome e queixa entram na página como HTML.** XSS é quando um dado digitado vira código na página. Um nome `<img src=x onerror="...">` executou JavaScript ao abrir a fila de triagem. Um `<b>` na queixa virou negrito. Corrigido: nome, queixa, código, prioridade e especialidade passam pela função `escaparHTML` antes do `innerHTML`. | `script.js:720`, `:725`, `:1377` e `:1381` (`innerHTML`) | navegador |
| S5 | ✅ média | **A classificação pode ser confirmada de novo.** Na mesma tela, depois de confirmar Amarelo, deu para trocar para Vermelho e confirmar outra vez. Cada confirmação muda a `horarioTriagem`, e o paciente muda de lugar na fila. Também dá para voltar um paciente de "Em atendimento" para "Aguardando atendimento". Corrigido: só classifica paciente "Aguardando triagem", e o botão fica desabilitado depois da confirmação. | `script.js:539-567` | navegador |
| S6 | ✅ média | **O desempate usa a hora da triagem, não a da chegada** (contraria a spec 4.3). Com a mesma cor, quem é triado primeiro passa à frente de quem chegou antes. No navegador, o S1 escondeu esse efeito, porque chamou os dois. Corrigido: o desempate usa o horário de chegada e, empatando, a `ordemChegada` (ou a ordem de cadastro nos dados antigos). | `script.js:2255-2262` e `painel-paciente.html:462` | código |
| S7 | ✅ média | **A lista "Pacientes aguardando atendimento" do dashboard não segue a prioridade.** A lista fica na ordem de cadastro. Um Azul apareceu acima de um Vermelho. Corrigido: a lista usa a mesma ordenação do painel (`compararPrioridade`). | `script.js:1332-1340` | navegador |
| S8 | ✅ média | **O cadastro aceita dados inválidos.** Foram aceitos nome e queixa só com espaços e idade -5. A idade -5 entra na faixa "0-12" do gráfico e fica gravada como texto (`"-5"`). Corrigido: nome e queixa passam por `trim()` e não podem ficar vazios; a idade precisa ser inteira de 0 a 130 e é gravada como número. | `index.html:166-192` e `script.js:11-15` | navegador |
| S9 | ✅ baixa | **A máscara de telefone erra no fixo.** `1123456789` virou `(11) 23456-789`. Telefone incompleto, como `(11) 1`, também passa. Corrigido: com 10 dígitos a máscara usa o formato fixo `(11) 2345-6789`, e telefone sem 10 ou 11 dígitos é recusado. | `script.js:285` | navegador |
| S10 | ✅ baixa | **`localStorage` corrompido derruba a página.** Com `pacientes = "x"`, o dashboard lança `SyntaxError` no `JSON.parse` e não carrega nada. Não há `try/catch`. Corrigido: toda leitura passa por `lerLista`, que usa `try/catch` e devolve lista vazia se o dado estiver corrompido. | `script.js:1232` e outros `JSON.parse` | navegador |
| S11 | ✅ baixa | **"Atendimentos do dia" conta todos os cadastrados.** Com 2 aguardando atendimento, 1 aguardando triagem e nenhum atendido, o card mostrou 3. "Total histórico" inclui o dia de hoje. Corrigido: o card e o histórico contam só os pacientes "Em atendimento"; o total histórico inclui hoje de propósito, para bater com o gráfico e não mudar na virada do dia. | `script.js:1239` e `:2018` | navegador |
| S12 | ✅ | A triagem aceita confirmar sem especialidade e sem sala. O alerta mostra "Especialidade: " vazio. Corrigido: a confirmação exige especialidade e sala. | `triagem.html` | navegador |
| S13 | ✅ | "Chamar próximo" no modo triagem não muda o status. Cliques seguidos chamam sempre o mesmo paciente. Corrigido: o paciente chamado recebe a marca `chamadoTriagem` e o próximo clique chama o seguinte; se todos já foram chamados, volta ao chamado há mais tempo. | `script.js:2182-2211` | código |
| S14 | ✅ | O tempo de espera só atualiza ao recarregar a página (não há `setInterval`). Sem `horarioChegada`, aparece "NaNh NaNmin". Corrigido: a fila é redesenhada a cada minuto com `setInterval`, e sem `horarioChegada` aparece "Sem horário de chegada". | `script.js:744` e `:930-964` | código |
| S15 | ✅ | O fallback do Chart.js não funciona: trocar o `src` de um `<script>` que já falhou não faz o navegador baixar de novo. A URL principal também não fixa a versão. Corrigido: a URL fixa a versão 4.5.0, e o `onerror` cria um novo `<script>` do cdnjs que redesenha os gráficos ao carregar. | `dashboard.html:643-646` | código |
| S16 | ✅ | "Rechamar" depois de trocar de modo anuncia um paciente de consulta como "CHAMADO PARA TRIAGEM". Corrigido: o painel guarda o tipo da última chamada, e o "Rechamar" usa esse tipo. | `painel-paciente.html` | código |
| S17 | ✅ média | **O painel da TV não acompanha as chamadas.** A última chamada ficava só numa variável da página. Ao recarregar, ou com a chamada feita em outra aba, o painel não mostrava ninguém e o "Rechamar" dizia "Nenhum paciente foi chamado ainda.". Corrigido: cada chamada (painel ou "Iniciar triagem") é salva em `ultimaChamada` no `localStorage`, o painel a restaura ao abrir e escuta o evento `storage` para atualizar na hora; o status antigo é normalizado e a marca `chamadoTriagem` some na classificação e na virada do dia. | `painel-paciente.html` e bloco do painel no `script.js` | navegador |

Sem problema: os links entre as páginas, os caminhos `../css/style.css` e `../js/script.js` e os
IDs usados pelo JS. Com dados válidos, nenhuma página deu erro no console ao abrir.

### O que a API já resolve

O site agora usa a API. Com isso, alguns bugs do site deixaram de existir:

- **S2:** os dados só se perdem quando o servidor é reiniciado, não na virada do dia.
- **S3:** o código é sequencial (`P001`, `P002`...) e gerado pelo backend.
- **S5:** classificar duas vezes devolve 409, e o site mostra a mensagem.
- **S6** e **S7:** a ordem da fila vem do backend (cor e, empatando, chegada); o site não reordena.
- **S8:** nome e idade são validados no backend (e continuam validados no formulário).
- **S10:** os dados saíram do `localStorage`.
- **S13**, **S16** e **S17:** a chamada para a triagem tira o paciente da fila no servidor; o painel
  lê a última chamada de `GET /api/painel`, inclusive o tipo, e o "Rechamar" usa `POST /api/painel/rechamar`.

As correções que dependem do próprio site continuam no `script.js`, já com a API:

- **S1:** cada botão tem um só listener e fica desabilitado durante o pedido; clique duplo não chama a API duas vezes.
- **S4:** todo texto do usuário passa por `escaparHTML` antes de entrar no HTML.
- **S9**, **S11**, **S12**, **S14** e **S15** seguem corrigidos (máscara do telefone, contagem de
  atendimentos, especialidade e sala obrigatórias, tempo de espera atualizado, Chart.js reserva).

Nenhum dos itens S1–S17 está pendente.
