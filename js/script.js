// TRIAGEM HOSPITALAR - SITE
// Todos os dados vêm da API Java (backend/). O próprio backend serve o site,
// então a API fica no mesmo endereço, em /api.
// As filas e a ordem de atendimento são decididas no Java:
// ArrayDeque (fila de triagem), PriorityQueue (fila de atendimento) e LinkedHashMap (busca por código).

const API = "/api";

// Intervalos de atualização automática (em milissegundos)
const INTERVALO_PAINEL = 2000;
const INTERVALO_FILAS = 4000;
const INTERVALO_SAUDE = 10000;

const CORES = ["Vermelho", "Laranja", "Amarelo", "Verde", "Azul"];


// ESCAPE DE HTML
// Impede que nome ou queixa virem código na página.

function escaparHTML(texto) {

    if (texto === undefined || texto === null) {

        return "";

    }

    return String(texto)
        .replace(/&/g, "&amp;")
        .replace(/</g, "&lt;")
        .replace(/>/g, "&gt;")
        .replace(/"/g, "&quot;")
        .replace(/'/g, "&#39;");

}


// COMUNICAÇÃO COM A API

class ErroApi extends Error {

    constructor(status, mensagem) {

        super(mensagem);

        // 0 = sem conexão com o servidor
        this.status = status;

    }

}

// Faz o pedido e devolve o JSON da resposta.
// 204 (fila vazia) devolve null. Erros viram ErroApi com a mensagem do servidor.

async function api(caminho, opcoes) {

    const config = {
        method: (opcoes && opcoes.metodo) || "GET",
        headers: {},
        cache: "no-store"
    };

    if (opcoes && opcoes.corpo !== undefined) {

        config.headers["Content-Type"] = "application/json";

        config.body = JSON.stringify(opcoes.corpo);

    }

    let resposta;

    try {

        resposta = await fetch(API + caminho, config);

    } catch (erro) {

        marcarServidor(false);

        throw new ErroApi(
            0,
            "Sem conexão com o servidor. Verifique se o backend está ligado e tente de novo."
        );

    }

    // 502, 503 e 504: o servidor está fora do ar (ou acordando, na hospedagem)

    if (resposta.status >= 502 && resposta.status <= 504) {

        marcarServidor(false);

        throw new ErroApi(
            0,
            "O servidor não está respondendo. Aguarde alguns segundos e tente de novo."
        );

    }

    marcarServidor(true);

    if (resposta.status === 204) {

        return null;

    }

    let dados = null;

    try {

        dados = await resposta.json();

    } catch (erro) {

        dados = null;

    }

    if (!resposta.ok) {

        const mensagem =
            dados && dados.erro
                ? dados.erro
                : "Erro " + resposta.status + " no servidor.";

        throw new ErroApi(resposta.status, mensagem);

    }

    return dados;

}

// Mensagem amigável para mostrar ao usuário

function mensagemErro(acao, erro) {

    if (!(erro instanceof ErroApi)) {

        console.error(erro);

        return "Não foi possível " + acao + ". Erro inesperado na página.";

    }

    if (erro.status === 0) {

        return "Não foi possível " + acao + ".\n\n" + erro.message;

    }

    if (erro.status === 404) {

        return "Não encontrado: " + erro.message;

    }

    if (erro.status === 409) {

        return "Não foi possível " + acao + ": " + erro.message;

    }

    return "Não foi possível " + acao + ": " + erro.message;

}

// Desabilita o botão enquanto o pedido está em andamento.
// Evita que um clique duplo chame a API duas vezes.

async function comBotao(botao, tarefa) {

    if (botao) {

        if (botao.dataset.ocupado === "1") {

            return undefined;

        }

        botao.dataset.ocupado = "1";

        botao.disabled = true;

        botao.setAttribute("aria-busy", "true");

    }

    try {

        return await tarefa();

    } finally {

        if (botao) {

            delete botao.dataset.ocupado;

            botao.disabled = false;

            botao.removeAttribute("aria-busy");

        }

    }

}

// Roda a função agora e depois a cada intervalo, sem sobrepor execuções.
// Ao voltar para a aba, atualiza na hora.

function atualizarSempre(funcao, intervalo) {

    let rodando = false;

    async function executar() {

        if (rodando) {

            return;

        }

        rodando = true;

        try {

            await funcao();

        } catch (erro) {

            if (!(erro instanceof ErroApi)) {

                console.error(erro);

            }

        } finally {

            rodando = false;

        }

    }

    executar();

    setInterval(executar, intervalo);

    document.addEventListener(
        "visibilitychange",
        function () {

            if (!document.hidden) {

                executar();

            }

        }
    );

    return executar;

}

// Caixa de aviso dentro de uma lista (servidor offline, erro ao carregar)

function htmlAviso(titulo, texto) {

    return `
        <div class="empty-state erro">
            <i class="bi bi-wifi-off"></i>
            <h3>${escaparHTML(titulo)}</h3>
            <p>${escaparHTML(texto)}</p>
        </div>
    `;

}


// INDICADOR DO SERVIDOR (#statusServidor)
// O CSS mostra o texto conforme a classe: .online ou .offline.

const statusServidor =
    document.getElementById("statusServidor");

let servidorOnline = null;

// Data de hoje no relógio do servidor ("2026-11-29")
let dataServidor = null;

function marcarServidor(online) {

    if (servidorOnline === online) {

        return;

    }

    servidorOnline = online;

    if (statusServidor) {

        statusServidor.classList.toggle("online", online);

        statusServidor.classList.toggle("offline", !online);

        statusServidor.title =
            online
                ? "Conectado ao servidor"
                : "Sem conexão com o servidor. A página volta a atualizar sozinha quando ele responder.";

    }

}

async function verificarServidor() {

    try {

        const saude =
            await api("/saude");

        if (saude && typeof saude.horario === "string") {

            dataServidor =
                saude.horario.slice(0, 10);

        }

    } catch (erro) {

        // marcarServidor(false) já foi chamado em api()

    }

}


// LIMPEZA DO LOCALSTORAGE ANTIGO
// O site guardava tudo no navegador. Agora os dados ficam no servidor.

try {

    [
        "pacientes",
        "contadorCodigo",
        "ultimaChamada",
        "pacienteEmTriagem",
        "historicoAtendimentos",
        "ultimaDataSistema"
    ].forEach(
        function (chave) {

            localStorage.removeItem(chave);

        }
    );

} catch (erro) {

    // Navegador sem localStorage: nada a limpar

}


// DATAS E HORÁRIOS

function obterDataHoje() {

    const hoje = new Date();

    const ano = hoje.getFullYear();

    const mes = String(hoje.getMonth() + 1).padStart(2, "0");

    const dia = String(hoje.getDate()).padStart(2, "0");

    return `${ano}-${mes}-${dia}`;

}

function atualizarDatas() {

    const meses = [
        "janeiro", "fevereiro", "março", "abril", "maio", "junho",
        "julho", "agosto", "setembro", "outubro", "novembro", "dezembro"
    ];

    const hoje = new Date();

    const data =
        String(hoje.getDate()).padStart(2, "0") +
        " de " + meses[hoje.getMonth()] +
        " de " + hoje.getFullYear();

    const dataAtual = document.getElementById("dataAtual");

    const dataPainel = document.getElementById("dataPainel");

    if (dataAtual) {

        dataAtual.textContent = data;

    }

    if (dataPainel) {

        dataPainel.textContent = data;

    }

}

atualizarDatas();

// "2026-11-29T10:05:00" (horário do servidor) → "10:05"

function formatarHorario(data) {

    const dataObj = new Date(data);

    if (!data || isNaN(dataObj.getTime())) {

        return "--:--";

    }

    return String(dataObj.getHours()).padStart(2, "0") +
        ":" +
        String(dataObj.getMinutes()).padStart(2, "0");

}

function calcularEspera(data) {

    const chegada = new Date(data);

    if (!data || isNaN(chegada.getTime())) {

        return "Sem horário de chegada";

    }

    const minutos =
        Math.max(0, Math.floor((new Date() - chegada) / 60000));

    if (minutos < 1) {

        return "Agora";

    }

    if (minutos < 60) {

        return `${minutos} min aguardando`;

    }

    const horas = Math.floor(minutos / 60);

    const resto = minutos % 60;

    return resto === 0
        ? `${horas}h aguardando`
        : `${horas}h ${resto}min aguardando`;

}

// 754 segundos → "12 min 34 s"

function formatarDuracao(segundos) {

    const total = Math.max(0, Math.round(Number(segundos) || 0));

    if (total < 60) {

        return total + " s";

    }

    const horas = Math.floor(total / 3600);

    const minutos = Math.floor((total % 3600) / 60);

    if (horas > 0) {

        return horas + " h " + minutos + " min";

    }

    const resto = total % 60;

    return resto === 0
        ? minutos + " min"
        : minutos + " min " + resto + " s";

}


// NOVO DIA
// Se ainda há atendidos de um dia anterior, o servidor encerra aquele dia:
// os atendidos vão para o histórico e quem aguarda continua na fila (POST /api/novo-dia).

async function verificarNovoDia(pacientes) {

    const hoje =
        dataServidor || obterDataHoje();

    const temAtendidoAntigo =
        pacientes.some(
            function (paciente) {

                return (
                    paciente.status === "Em atendimento" ||
                    paciente.status === "Atendido"
                ) &&
                    typeof paciente.horarioAtendimento === "string" &&
                    paciente.horarioAtendimento.slice(0, 10) < hoje;

            }
        );

    if (!temAtendidoAntigo) {

        return false;

    }

    await api("/novo-dia", { metodo: "POST" });

    return true;

}


// INÍCIO COMUM A TODAS AS PÁGINAS

async function iniciarPagina() {

    await verificarServidor();

    try {

        const pacientes = await api("/pacientes");

        await verificarNovoDia(pacientes || []);

    } catch (erro) {

        // Offline: o indicador já mostra. As telas tentam de novo sozinhas.

    }

}

const inicioPagina = iniciarPagina();

setInterval(verificarServidor, INTERVALO_SAUDE);


// CADASTRO DE PACIENTE (index.html)

const formulario = document.getElementById("formCadastro");

if (formulario) {

    formulario.addEventListener("submit", async function (event) {

        event.preventDefault();

        const nome = document.getElementById("nome").value.trim();
        const idadeTexto = document.getElementById("idade").value.trim();
        const telefone = document.getElementById("telefone").value;
        const endereco = document.getElementById("endereco").value.trim();
        const queixa = document.getElementById("queixa").value.trim();

        // Valida os dados (o servidor valida de novo)

        const idade = Number(idadeTexto);

        if (!nome) {

            alert("Erro: informe o nome do paciente.");

            return;

        }

        if (
            idadeTexto === "" ||
            !Number.isInteger(idade) ||
            idade < 0 ||
            idade > 130
        ) {

            alert("Erro: informe uma idade entre 0 e 130.");

            return;

        }

        const digitosTelefone = telefone.replace(/\D/g, "");

        if (
            digitosTelefone.length > 0 &&
            digitosTelefone.length !== 10 &&
            digitosTelefone.length !== 11
        ) {

            alert("Erro: telefone incompleto. Use DDD + número.");

            return;

        }

        if (!queixa) {

            alert("Erro: informe a queixa principal.");

            return;

        }

        const botao =
            formulario.querySelector("button[type='submit']");

        await comBotao(botao, async function () {

            let paciente;

            try {

                // O código (P001, P002...) é gerado pelo servidor

                paciente = await api("/pacientes", {
                    metodo: "POST",
                    corpo: {
                        nome: nome,
                        idade: idade,
                        telefone: telefone,
                        endereco: endereco,
                        queixa: queixa
                    }
                });

            } catch (erro) {

                alert(mensagemErro("cadastrar o paciente", erro));

                return;

            }

            // Mostra a confirmação

            const confirmacao = document.getElementById("confirmacaoCadastro");
            const codigoPaciente = document.getElementById("codigoPaciente");
            const tituloCadastro = document.getElementById("tituloCadastro");

            if (confirmacao && codigoPaciente) {

                codigoPaciente.textContent = paciente.codigo;

                confirmacao.style.display = "block";

                formulario.style.display = "none";

                if (tituloCadastro) {

                    tituloCadastro.style.display = "none";

                }

            }

        });

    });

}


// IMPRIMIR CÓDIGO

const btnImprimirCodigo =
    document.getElementById("btnImprimirCodigo");

if (btnImprimirCodigo) {

    btnImprimirCodigo.addEventListener(
        "click",
        function () {

            const codigo =
                escaparHTML(
                    document.getElementById("codigoPaciente").textContent.trim()
                );

            const janela =
                window.open("", "_blank", "width=500,height=500");

            if (!janela) {

                alert("O navegador bloqueou a janela de impressão. Libere os pop-ups deste site.");

                return;

            }

            janela.document.write(`
                <!DOCTYPE html>
                <html lang="pt-BR">
                <head>
                    <meta charset="UTF-8">
                    <title>Código do Paciente</title>
                    <style>
                        body { font-family: Arial, sans-serif; text-align: center; padding: 50px; }
                        h2 { margin-bottom: 30px; }
                        .codigo { font-size: 60px; font-weight: bold; margin: 30px 0; }
                        p { font-size: 18px; }
                    </style>
                </head>
                <body>
                    <h2>Triagem Hospitalar</h2>
                    <p>Código do paciente</p>
                    <div class="codigo">${codigo}</div>
                    <p>Aguarde sua chamada.</p>
                </body>
                </html>
            `);

            janela.document.close();

            janela.print();

        }
    );

}


// NOVO CADASTRO

const btnNovoCadastro =
    document.getElementById("btnNovoCadastro");

if (btnNovoCadastro) {

    btnNovoCadastro.addEventListener(
        "click",
        function () {

            if (formulario) {

                formulario.reset();

                formulario.style.display = "block";

            }

            const confirmacao = document.getElementById("confirmacaoCadastro");

            if (confirmacao) {

                confirmacao.style.display = "none";

            }

            const tituloCadastro = document.getElementById("tituloCadastro");

            if (tituloCadastro) {

                tituloCadastro.style.display = "flex";

            }

        }
    );

}


// MÁSCARA DE TELEFONE

const campoTelefone =
    document.getElementById("telefone");

if (campoTelefone) {

    campoTelefone.addEventListener(
        "input",
        function () {

            let valor = campoTelefone.value.replace(/\D/g, "");

            if (valor.length > 11) {

                valor = valor.substring(0, 11);

            }

            if (valor.length === 11) {

                // Celular: (11) 98765-4321
                valor = valor.replace(/^(\d{2})(\d{5})(\d{4})$/, "($1) $2-$3");

            } else if (valor.length > 6) {

                // Fixo: (11) 2345-6789
                valor = valor.replace(/^(\d{2})(\d{4})(\d{0,4})$/, "($1) $2-$3");

            } else if (valor.length > 2) {

                valor = valor.replace(/^(\d{2})(\d{0,5})$/, "($1) $2");

            }

            campoTelefone.value = valor;

        }
    );

}


// CLASSIFICAÇÃO DE RISCO (triagem.html)
// O paciente vem na URL: triagem.html?codigo=P001

const cardsRisco =
    document.querySelectorAll(".risk-card");

const btnConfirmar =
    document.getElementById("btnConfirmar");

let prioridadeSelecionada = null;

// Paciente em triagem, lido da API
let pacienteTriagem = null;

function podeConfirmar() {

    return Boolean(
        prioridadeSelecionada &&
        pacienteTriagem &&
        pacienteTriagem.status === "Aguardando triagem"
    );

}

if (cardsRisco.length > 0) {

    cardsRisco.forEach(
        function (card) {

            card.addEventListener(
                "click",
                function () {

                    // Remove a seleção anterior

                    cardsRisco.forEach(
                        function (item) {

                            item.classList.remove("selected");

                            const icone = item.querySelector(".risk-radio i");

                            if (icone) {

                                icone.className = "bi bi-circle";

                            }

                        }
                    );

                    // Seleciona o card

                    card.classList.add("selected");

                    const iconeSelecionado = card.querySelector(".risk-radio i");

                    if (iconeSelecionado) {

                        iconeSelecionado.className = "bi bi-check-circle-fill";

                    }

                    prioridadeSelecionada = card.dataset.priority;

                    if (btnConfirmar) {

                        btnConfirmar.disabled = !podeConfirmar();

                    }

                }
            );

        }
    );

}

if (btnConfirmar) {

    const textoPacienteTriagem =
        document.querySelector(".section-title p");

    function mostrarPacienteTriagem(texto) {

        if (textoPacienteTriagem) {

            textoPacienteTriagem.textContent = texto;

        }

    }

    async function carregarPacienteTriagem() {

        const codigo =
            new URLSearchParams(window.location.search).get("codigo");

        if (!codigo) {

            mostrarPacienteTriagem(
                "Nenhum paciente selecionado. Volte à fila de triagem e escolha um paciente."
            );

            return;

        }

        try {

            pacienteTriagem =
                await api("/pacientes/" + encodeURIComponent(codigo));

        } catch (erro) {

            mostrarPacienteTriagem(
                erro instanceof ErroApi && erro.status === 0
                    ? "Servidor offline: não foi possível carregar o paciente " + codigo + "."
                    : mensagemErro("carregar o paciente", erro)
            );

            return;

        }

        let texto =
            "Paciente " + pacienteTriagem.codigo +
            " · " + pacienteTriagem.nome +
            " · " + pacienteTriagem.idade + " anos";

        if (pacienteTriagem.queixa) {

            texto += " · Queixa: " + pacienteTriagem.queixa;

        }

        if (pacienteTriagem.status !== "Aguardando triagem") {

            texto +=
                " — já classificado (" +
                (pacienteTriagem.prioridade || "sem cor") +
                ", " + pacienteTriagem.status.toLowerCase() + ").";

        }

        mostrarPacienteTriagem(texto);

        btnConfirmar.disabled = !podeConfirmar();

    }

    carregarPacienteTriagem();


    // CONFIRMAR CLASSIFICAÇÃO

    btnConfirmar.addEventListener(
        "click",
        async function () {

            if (!prioridadeSelecionada) {

                alert("Erro: selecione uma classificação de risco.");

                return;

            }

            if (!pacienteTriagem) {

                alert("Erro: nenhum paciente selecionado para triagem.");

                return;

            }

            const especialidade = document.getElementById("especialidade").value;
            const sala = document.getElementById("sala").value;
            const observacao = document.getElementById("observacao").value.trim();

            if (!especialidade) {

                alert("Erro: selecione a especialidade.");

                return;

            }

            if (!sala) {

                alert("Erro: selecione a sala.");

                return;

            }

            let classificado = null;

            await comBotao(btnConfirmar, async function () {

                try {

                    classificado = await api(
                        "/pacientes/" + encodeURIComponent(pacienteTriagem.codigo) + "/classificacao",
                        {
                            metodo: "POST",
                            corpo: {
                                prioridade: prioridadeSelecionada,
                                especialidade: especialidade,
                                sala: sala,
                                observacao: observacao
                            }
                        }
                    );

                } catch (erro) {

                    alert(mensagemErro("classificar o paciente", erro));

                    // 409: já foi classificado (em outra aba, por exemplo)

                    if (erro instanceof ErroApi && erro.status === 409) {

                        pacienteTriagem.status = "Aguardando atendimento";

                    }

                }

            });

            if (!classificado) {

                btnConfirmar.disabled = !podeConfirmar();

                return;

            }

            // Impede uma segunda confirmação na mesma tela

            pacienteTriagem = classificado;

            btnConfirmar.disabled = true;

            alert(
                "Classificação realizada com sucesso!\n\n" +
                "Código: " + classificado.codigo +
                "\nPaciente: " + classificado.nome +
                "\nClassificação: " + classificado.prioridade +
                "\nEspecialidade: " + classificado.especialidade +
                "\nSala: " + (classificado.sala || "Não informada") +
                (classificado.posicao
                    ? "\n\nPosição na fila de atendimento: " + classificado.posicao + "º"
                    : "")
            );

            window.location.href = "fila-triagem.html";

        }
    );

}


// FILA DE TRIAGEM (fila-triagem.html)
// A ordem vem do servidor (ArrayDeque, ordem de chegada).

const listaPacientes =
    document.getElementById("listaPacientes");

const quantidadePacientes =
    document.getElementById("quantidadePacientes");

const semPacientes =
    document.getElementById("semPacientes");

let ultimaFilaTriagem = null;

if (listaPacientes) {

    // Botões da lista (a lista é redesenhada, então o clique é tratado no contêiner)

    listaPacientes.addEventListener(
        "click",
        function (evento) {

            const botao = evento.target.closest("button[data-acao]");

            if (!botao || !listaPacientes.contains(botao)) {

                return;

            }

            const codigo = botao.getAttribute("data-codigo");

            if (botao.dataset.acao === "chamar") {

                chamarParaTriagem(botao, codigo);

            } else {

                // Continuar a triagem de quem já foi chamado,
                // ou iniciar a de um paciente fora da vez

                window.location.href =
                    "triagem.html?codigo=" + encodeURIComponent(codigo);

            }

        }
    );

    inicioPagina.then(
        function () {

            atualizarSempre(carregarFilaTriagem, INTERVALO_FILAS);

        }
    );

}

async function chamarParaTriagem(botao, codigoEsperado) {

    let chamado;

    const concluiu = await comBotao(botao, async function () {

        try {

            // Tira o primeiro da fila (pollFirst do ArrayDeque) e anuncia no painel

            chamado = await api("/fila-triagem/chamar", { metodo: "POST" });

            return true;

        } catch (erro) {

            alert(mensagemErro("chamar o paciente", erro));

            return false;

        }

    });

    if (!concluiu) {

        return;

    }

    if (!chamado) {

        alert("Não há pacientes aguardando triagem.");

        carregarFilaTriagem();

        return;

    }

    if (chamado.codigo !== codigoEsperado) {

        alert(
            "A fila mudou em outra tela. O primeiro da fila agora era " +
            chamado.codigo + " (" + chamado.nome + "), que foi chamado."
        );

    }

    window.location.href =
        "triagem.html?codigo=" + encodeURIComponent(chamado.codigo);

}

async function carregarFilaTriagem() {

    let fila;
    let pacientes;

    try {

        const respostas = await Promise.all([
            api("/fila-triagem"),
            api("/pacientes")
        ]);

        fila = respostas[0] || [];

        pacientes = respostas[1] || [];

        if (await verificarNovoDia(pacientes)) {

            return carregarFilaTriagem();

        }

    } catch (erro) {

        if (ultimaFilaTriagem === null) {

            if (semPacientes) {

                semPacientes.style.display = "none";

            }

            listaPacientes.innerHTML =
                htmlAviso(
                    "Não foi possível carregar a fila",
                    erro instanceof ErroApi && erro.status === 0
                        ? "O servidor está offline. A fila aparece sozinha quando ele voltar."
                        : erro.message
                );

            ultimaFilaTriagem = "";

        }

        throw erro;

    }

    // Chamados para a triagem e ainda não classificados: já saíram da fila

    const emTriagem =
        pacientes.filter(
            function (paciente) {

                return paciente.status === "Aguardando triagem" &&
                    paciente.horarioChamadaTriagem &&
                    !paciente.posicao;

            }
        );

    // Só redesenha se algo mudou (ou a cada minuto, para o tempo de espera)

    const chave =
        JSON.stringify([fila, emTriagem]) +
        Math.floor(Date.now() / 60000);

    if (chave === ultimaFilaTriagem) {

        return;

    }

    // Não redesenha com um pedido em andamento

    if (listaPacientes.querySelector("[data-ocupado='1']")) {

        return;

    }

    ultimaFilaTriagem = chave;

    if (quantidadePacientes) {

        quantidadePacientes.textContent = fila.length;

    }

    if (fila.length === 0 && emTriagem.length === 0) {

        listaPacientes.innerHTML = "";

        if (semPacientes) {

            semPacientes.style.display = "flex";

        }

        return;

    }

    if (semPacientes) {

        semPacientes.style.display = "none";

    }

    const cardsEmTriagem =
        emTriagem.map(
            function (paciente) {

                return `
                    <div class="patient-card em-triagem">

                        <div class="patient-code">
                            <span>Em triagem</span>
                            <strong>${escaparHTML(paciente.codigo)}</strong>
                        </div>

                        <div class="patient-info">
                            <h3>${escaparHTML(paciente.nome)}</h3>
                            <p>
                                <i class="bi bi-chat-left-text"></i>
                                ${escaparHTML(paciente.queixa)}
                            </p>
                        </div>

                        <div class="patient-time">
                            <span>Chamado</span>
                            <strong>${formatarHorario(paciente.horarioChamadaTriagem)}</strong>
                            <small class="tempo-espera">${calcularEspera(paciente.horarioChegada)}</small>
                        </div>

                        <div class="patient-actions">
                            <button
                                type="button"
                                class="btn-iniciar"
                                data-acao="continuar"
                                data-codigo="${escaparHTML(paciente.codigo)}">
                                <i class="bi bi-clipboard2-pulse"></i>
                                Continuar triagem
                            </button>
                        </div>

                    </div>
                `;

            }
        );

    const cardsFila =
        fila.map(
            function (paciente, indice) {

                const primeiro = indice === 0;

                const botao =
                    primeiro
                        ? `
                            <button
                                type="button"
                                class="btn-iniciar"
                                data-acao="chamar"
                                data-codigo="${escaparHTML(paciente.codigo)}"
                                title="Tira o primeiro da fila e chama no painel">
                                <i class="bi bi-megaphone-fill"></i>
                                Chamar para triagem
                            </button>
                        `
                        : `
                            <button
                                type="button"
                                class="btn-iniciar secundario"
                                data-acao="iniciar"
                                data-codigo="${escaparHTML(paciente.codigo)}"
                                title="Iniciar a triagem fora da ordem da fila">
                                <i class="bi bi-play-fill"></i>
                                Iniciar triagem
                            </button>
                        `;

                return `
                    <div class="patient-card">

                        <div class="patient-code">
                            <span>${escaparHTML(paciente.posicao || indice + 1)}º · Senha</span>
                            <strong>${escaparHTML(paciente.codigo)}</strong>
                        </div>

                        <div class="patient-info">
                            <h3>${escaparHTML(paciente.nome)}</h3>
                            <p>
                                <i class="bi bi-chat-left-text"></i>
                                ${escaparHTML(paciente.queixa)}
                            </p>
                        </div>

                        <div class="patient-time">
                            <span>Chegada</span>
                            <strong>${formatarHorario(paciente.horarioChegada)}</strong>
                            <small class="tempo-espera">${calcularEspera(paciente.horarioChegada)}</small>
                        </div>

                        <div class="patient-actions">
                            ${botao}
                        </div>

                    </div>
                `;

            }
        );

    listaPacientes.innerHTML =
        cardsEmTriagem.concat(cardsFila).join("");

}


// DASHBOARD DA EQUIPE (dashboard.html)

const totalPacientes = document.getElementById("totalPacientes");
const aguardandoTriagem = document.getElementById("aguardandoTriagem");
const aguardandoAtendimento = document.getElementById("aguardandoAtendimento");
const emAtendimento = document.getElementById("emAtendimento");
const listaAtendimento = document.getElementById("listaAtendimento");
const semAtendimento = document.getElementById("semAtendimento");
const listaEmAtendimento = document.getElementById("listaEmAtendimento");
const semEmAtendimento = document.getElementById("semEmAtendimento");

// Gráficos já desenhados, por id do canvas
const graficos = {};

// Últimos dados recebidos (o Chart.js reserva redesenha com eles)
let dadosDashboard = null;

let chaveListaAtendimento = null;
let chaveListaEmAtendimento = null;

// Atualização imediata depois de uma ação (definida quando o dashboard inicia)
let atualizarDashboard = function () {};

if (totalPacientes) {

    // Alterar prioridade (select) e finalizar (botão)

    if (listaAtendimento) {

        listaAtendimento.addEventListener(
            "change",
            function (evento) {

                const seletor = evento.target.closest("select[data-codigo]");

                if (seletor) {

                    alterarPrioridade(seletor);

                }

            }
        );

    }

    if (listaEmAtendimento) {

        listaEmAtendimento.addEventListener(
            "click",
            function (evento) {

                const botao = evento.target.closest("button[data-acao='finalizar']");

                if (botao) {

                    finalizarAtendimento(botao);

                }

            }
        );

    }

    inicioPagina.then(
        function () {

            atualizarDashboard = atualizarSempre(carregarDashboard, INTERVALO_FILAS);

        }
    );

}

async function alterarPrioridade(seletor) {

    const codigo = seletor.getAttribute("data-codigo");

    const anterior = seletor.getAttribute("data-atual");

    const nova = seletor.value;

    if (nova === anterior) {

        return;

    }

    await comBotao(seletor, async function () {

        try {

            const paciente = await api(
                "/pacientes/" + encodeURIComponent(codigo) + "/prioridade",
                { metodo: "PUT", corpo: { prioridade: nova } }
            );

            seletor.setAttribute("data-atual", paciente.prioridade);

        } catch (erro) {

            seletor.value = anterior;

            alert(mensagemErro("alterar a prioridade", erro));

        }

    });

    // Mostra a nova posição na hora

    chaveListaAtendimento = null;

    atualizarDashboard();

}

async function finalizarAtendimento(botao) {

    const codigo = botao.getAttribute("data-codigo");

    const nome = botao.getAttribute("data-nome") || "";

    if (!confirm("Finalizar o atendimento de " + codigo + " " + nome + "?")) {

        return;

    }

    await comBotao(botao, async function () {

        try {

            await api(
                "/pacientes/" + encodeURIComponent(codigo) + "/finalizacao",
                { metodo: "POST" }
            );

        } catch (erro) {

            alert(mensagemErro("finalizar o atendimento", erro));

        }

    });

    chaveListaEmAtendimento = null;

    atualizarDashboard();

}

async function carregarDashboard() {

    let estatisticas;
    let pacientes;
    let filaAtendimento;
    let historico;

    try {

        const respostas = await Promise.all([
            api("/estatisticas"),
            api("/pacientes"),
            api("/fila-atendimento"),
            api("/historico")
        ]);

        estatisticas = respostas[0];

        pacientes = respostas[1] || [];

        filaAtendimento = respostas[2] || [];

        historico = respostas[3] || [];

        if (await verificarNovoDia(pacientes)) {

            return carregarDashboard();

        }

    } catch (erro) {

        if (dadosDashboard === null && listaAtendimento) {

            semAtendimento.style.display = "none";

            listaAtendimento.innerHTML =
                htmlAviso(
                    "Não foi possível carregar o dashboard",
                    erro instanceof ErroApi && erro.status === 0
                        ? "O servidor está offline. Os dados aparecem sozinhos quando ele voltar."
                        : erro.message
                );

            chaveListaAtendimento = null;

        }

        throw erro;

    }

    dadosDashboard = {
        estatisticas: estatisticas,
        pacientes: pacientes,
        historico: historico
    };


    // CONTADORES (GET /api/estatisticas)

    // Atendimentos do dia: "Em atendimento" + "Atendido"
    totalPacientes.textContent = estatisticas.atendidos;

    aguardandoTriagem.textContent = estatisticas.aguardandoTriagem;

    aguardandoAtendimento.textContent = estatisticas.aguardandoAtendimento;

    emAtendimento.textContent = estatisticas.emAtendimento;

    CORES.forEach(
        function (cor) {

            const elemento = document.getElementById("total" + cor);

            if (elemento) {

                elemento.textContent = estatisticas.porCor[cor] || 0;

            }

        }
    );


    // FILA DE ATENDIMENTO, na ordem do servidor (PriorityQueue)

    desenharFilaAtendimento(filaAtendimento);


    // PACIENTES EM ATENDIMENTO

    desenharEmAtendimento(
        pacientes.filter(
            function (paciente) {

                return paciente.status === "Em atendimento";

            }
        )
    );


    // GRÁFICOS E INDICADORES

    atualizarGraficos();

}

function desenharFilaAtendimento(fila) {

    if (!listaAtendimento) {

        return;

    }

    const chave = JSON.stringify(fila);

    // Não redesenha se nada mudou, nem com o select aberto ou um pedido em andamento

    if (
        chave === chaveListaAtendimento ||
        listaAtendimento.contains(document.activeElement) ||
        listaAtendimento.querySelector("[data-ocupado='1']")
    ) {

        return;

    }

    chaveListaAtendimento = chave;

    if (fila.length === 0) {

        listaAtendimento.innerHTML = "";

        semAtendimento.style.display = "block";

        return;

    }

    semAtendimento.style.display = "none";

    listaAtendimento.innerHTML =
        fila.map(
            function (paciente, indice) {

                const opcoes =
                    CORES.map(
                        function (cor) {

                            return `<option value="${cor}"${cor === paciente.prioridade ? " selected" : ""}>${cor}</option>`;

                        }
                    ).join("");

                const local =
                    [paciente.especialidade, paciente.sala]
                        .filter(Boolean)
                        .join(" · ") || "Não informado";

                return `
                    <div class="dashboard-patient">

                        <div class="dashboard-patient-code">
                            ${escaparHTML(paciente.codigo)}
                        </div>

                        <div class="dashboard-patient-info">
                            <strong>${escaparHTML(paciente.posicao || indice + 1)}º · ${escaparHTML(paciente.nome)}</strong>
                            <span>
                                Chegada ${formatarHorario(paciente.horarioChegada)} ·
                                Queixa: ${escaparHTML(paciente.queixa)}
                            </span>
                        </div>

                        <div class="dashboard-patient-priority" data-cor="${escaparHTML(paciente.prioridade)}">
                            ${escaparHTML(paciente.prioridade)}
                        </div>

                        <div class="dashboard-patient-specialty">
                            ${escaparHTML(local)}
                        </div>

                        <div>
                            <select
                                class="form-select form-select-sm seletor-prioridade"
                                data-codigo="${escaparHTML(paciente.codigo)}"
                                data-atual="${escaparHTML(paciente.prioridade)}"
                                aria-label="Alterar prioridade de ${escaparHTML(paciente.codigo)}"
                                title="Alterar prioridade">
                                ${opcoes}
                            </select>
                        </div>

                    </div>
                `;

            }
        ).join("");

}

function desenharEmAtendimento(pacientes) {

    if (!listaEmAtendimento) {

        return;

    }

    const chave = JSON.stringify(pacientes);

    if (
        chave === chaveListaEmAtendimento ||
        listaEmAtendimento.querySelector("[data-ocupado='1']")
    ) {

        return;

    }

    chaveListaEmAtendimento = chave;

    if (pacientes.length === 0) {

        listaEmAtendimento.innerHTML = "";

        if (semEmAtendimento) {

            semEmAtendimento.style.display = "block";

        }

        return;

    }

    if (semEmAtendimento) {

        semEmAtendimento.style.display = "none";

    }

    listaEmAtendimento.innerHTML =
        pacientes.map(
            function (paciente) {

                const espera =
                    paciente.tempoEsperaMinutos === null ||
                    paciente.tempoEsperaMinutos === undefined
                        ? ""
                        : " · Esperou " + paciente.tempoEsperaMinutos + " min";

                return `
                    <div class="dashboard-patient">

                        <div class="dashboard-patient-code">
                            ${escaparHTML(paciente.codigo)}
                        </div>

                        <div class="dashboard-patient-info">
                            <strong>${escaparHTML(paciente.nome)}</strong>
                            <span>
                                Início ${formatarHorario(paciente.horarioAtendimento)}${escaparHTML(espera)}
                            </span>
                        </div>

                        <div class="dashboard-patient-priority" data-cor="${escaparHTML(paciente.prioridade)}">
                            ${escaparHTML(paciente.prioridade)}
                        </div>

                        <div class="dashboard-patient-specialty">
                            ${escaparHTML([paciente.especialidade, paciente.sala].filter(Boolean).join(" · ") || "Não informado")}
                        </div>

                        <div>
                            <button
                                type="button"
                                class="btn-iniciar"
                                data-acao="finalizar"
                                data-codigo="${escaparHTML(paciente.codigo)}"
                                data-nome="${escaparHTML(paciente.nome)}">
                                <i class="bi bi-check2-circle"></i>
                                Finalizar
                            </button>
                        </div>

                    </div>
                `;

            }
        ).join("");

}

// Conta queixas e faixas etárias dos pacientes do dia

function resumirPacientes(pacientes) {

    const resumo = {
        queixas: {},
        idades: { "0-12": 0, "13-17": 0, "18-29": 0, "30-59": 0, "60+": 0 }
    };

    pacientes.forEach(
        function (paciente) {

            const queixa =
                String(paciente.queixa || "").trim() || "Não informado";

            resumo.queixas[queixa] = (resumo.queixas[queixa] || 0) + 1;

            const idade = Number(paciente.idade);

            if (!Number.isFinite(idade) || idade < 0) {

                return;

            }

            const faixa =
                idade <= 12 ? "0-12"
                    : idade <= 17 ? "13-17"
                        : idade <= 29 ? "18-29"
                            : idade <= 59 ? "30-59"
                                : "60+";

            resumo.idades[faixa]++;

        }
    );

    return resumo;

}

// Item com o maior valor de um objeto { nome: quantidade }; null se todos são zero

function maiorItem(objeto) {

    const lista =
        Object.entries(objeto)
            .filter(function (item) { return item[1] > 0; })
            .sort(function (a, b) { return b[1] - a[1]; });

    return lista.length > 0 ? lista[0][0] : null;

}

// Desenha o gráfico ou só troca os dados, sem piscar a cada atualização

function desenharGrafico(id, configuracao) {

    const canvas = document.getElementById(id);

    if (!canvas) {

        return;

    }

    const existente = graficos[id];

    if (existente) {

        existente.data.labels = configuracao.data.labels;

        existente.data.datasets.forEach(
            function (dataset, indice) {

                dataset.data = configuracao.data.datasets[indice].data;

            }
        );

        existente.update();

        return;

    }

    graficos[id] = new Chart(canvas, configuracao);

}

// Também chamada pelo dashboard.html quando o Chart.js reserva termina de carregar

function atualizarGraficos() {

    if (!dadosDashboard) {

        return;

    }

    const estatisticas = dadosDashboard.estatisticas;

    const resumoHoje = resumirPacientes(dadosDashboard.pacientes);

    const hoje = dataServidor || obterDataHoje();

    // Histórico dos dias encerrados (GET /api/historico) + os atendidos de hoje.
    // Se hoje já foi encerrado uma vez, os dois totais se somam.

    const dias =
        dadosDashboard.historico
            .filter(function (item) { return typeof item.data === "string"; })
            .map(function (item) { return { data: item.data, total: Number(item.total) || 0 }; });

    const diaHoje =
        dias.find(function (item) { return item.data === hoje; });

    if (diaHoje) {

        diaHoje.total += estatisticas.atendidos;

    } else {

        dias.push({ data: hoje, total: estatisticas.atendidos });

    }

    dias.sort(function (a, b) { return a.data.localeCompare(b.data); });

    atualizarIndicadores(estatisticas, resumoHoje, dias);

    if (typeof Chart === "undefined") {

        // Se o CDN reserva ainda está carregando, os gráficos são desenhados quando ele terminar.

        if (!window.chartReservaCarregando && !window.chartAvisado) {

            window.chartAvisado = true;

            console.warn("Chart.js não foi carregado: os gráficos ficam vazios.");

        }

        return;

    }

    const escalaInteira = {
        y: { beginAtZero: true, ticks: { precision: 0 } }
    };

    desenharGrafico("graficoAtendimentos", {
        type: "bar",
        data: {
            labels: dias.map(function (item) {
                const partes = item.data.split("-");
                return partes[2] + "/" + partes[1];
            }),
            datasets: [{
                label: "Atendimentos",
                data: dias.map(function (item) { return item.total; }),
                borderWidth: 1
            }]
        },
        options: { responsive: true, maintainAspectRatio: false, scales: escalaInteira }
    });

    desenharGrafico("graficoRisco", {
        type: "doughnut",
        data: {
            labels: CORES,
            datasets: [{
                data: CORES.map(function (cor) { return estatisticas.porCor[cor] || 0; }),
                backgroundColor: ["#dc3545", "#fd7e14", "#ffc107", "#198754", "#0d6efd"],
                borderWidth: 1
            }]
        },
        options: { responsive: true, maintainAspectRatio: false }
    });

    const queixas =
        Object.entries(resumoHoje.queixas)
            .sort(function (a, b) { return b[1] - a[1]; })
            .slice(0, 5);

    desenharGrafico("graficoQueixas", {
        type: "bar",
        data: {
            labels: queixas.map(function (item) { return item[0]; }),
            datasets: [{
                label: "Quantidade",
                data: queixas.map(function (item) { return item[1]; }),
                borderWidth: 1
            }]
        },
        options: {
            indexAxis: "y",
            responsive: true,
            maintainAspectRatio: false,
            scales: { x: { beginAtZero: true, ticks: { precision: 0 } } }
        }
    });

    const faixas = Object.keys(resumoHoje.idades);

    desenharGrafico("graficoIdade", {
        type: "bar",
        data: {
            labels: faixas,
            datasets: [{
                label: "Pacientes",
                data: faixas.map(function (faixa) { return resumoHoje.idades[faixa]; }),
                borderWidth: 1
            }]
        },
        options: { responsive: true, maintainAspectRatio: false, scales: escalaInteira }
    });

}

function escreverTexto(id, texto) {

    const elemento = document.getElementById(id);

    if (elemento) {

        elemento.textContent = texto;

    }

}

function atualizarIndicadores(estatisticas, resumoHoje, dias) {

    escreverTexto("idadePredominante", maiorItem(resumoHoje.idades) || "-");

    escreverTexto("queixaPrincipal", maiorItem(resumoHoje.queixas) || "-");

    escreverTexto("riscoPrincipal", maiorItem(estatisticas.porCor) || "-");

    // Inclui hoje, para bater com o gráfico de atendimentos por dia

    escreverTexto(
        "totalHistorico",
        dias.reduce(function (total, item) { return total + item.total; }, 0)
    );

    escreverTexto("totalCadastrados", estatisticas.total);

    escreverTexto("totalFinalizados", estatisticas.finalizados);

    escreverTexto(
        "tempoMedioEspera",
        estatisticas.atendidos > 0
            ? formatarDuracao(estatisticas.tempoMedioEsperaSegundos)
            : "-"
    );

    escreverTexto(
        "maiorTempoEspera",
        estatisticas.atendidos > 0
            ? formatarDuracao(estatisticas.maiorTempoEsperaSegundos)
            : "-"
    );

}

// Obs.: o dashboard.html chama carregarDashboard() quando o Chart.js reserva
// termina de carregar; ela busca os dados de novo e desenha os gráficos.


// PAINEL DO PACIENTE (painel-paciente.html)
// A TV consulta GET /api/painel a cada 2 s e anuncia quando o id da última chamada muda.

const painelBtnTriagem = document.getElementById("btnTriagem");
const painelBtnConsulta = document.getElementById("btnConsulta");
const painelBtnChamar = document.getElementById("btnChamar");
const painelBtnRechamar = document.getElementById("btnRechamar");
const painelSenha = document.getElementById("senhaAtual");
const painelNome = document.getElementById("nomeAtual");
const painelStatus = document.getElementById("textoStatus");
const painelDestino = document.getElementById("destinoAtual");
const painelTv = document.getElementById("painelTv");
const painelBtnTelaCheia = document.getElementById("btnTelaCheia");
const painelAnteriores = document.getElementById("chamadasAnteriores");
const painelResumoFilas = document.querySelector(".controle-titulo p");

if (
    painelBtnTriagem &&
    painelBtnConsulta &&
    painelBtnChamar
) {

    // Tipo de chamada escolhido (preferência local deste computador)

    let tipoChamada = "triagem";

    try {

        if (localStorage.getItem("painelTipoChamada") === "consulta") {

            tipoChamada = "consulta";

        }

    } catch (erro) {

        // Sem localStorage: fica "triagem"

    }

    // Chave (id + horário) da última chamada mostrada; undefined = painel ainda não carregou
    let ultimoIdMostrado;

    let chaveAnteriores = null;

    function escolherTipo(tipo) {

        tipoChamada = tipo;

        painelBtnTriagem.classList.toggle("ativo", tipo === "triagem");
        painelBtnTriagem.classList.toggle("active", tipo === "triagem");
        painelBtnConsulta.classList.toggle("ativo", tipo === "consulta");
        painelBtnConsulta.classList.toggle("active", tipo === "consulta");

        try {

            localStorage.setItem("painelTipoChamada", tipo);

        } catch (erro) {

            // Sem localStorage: a escolha vale só nesta página

        }

    }

    escolherTipo(tipoChamada);

    painelBtnTriagem.addEventListener("click", function () { escolherTipo("triagem"); });

    painelBtnConsulta.addEventListener("click", function () { escolherTipo("consulta"); });


    // CHAMAR PRÓXIMO

    painelBtnChamar.addEventListener(
        "click",
        async function () {

            const tipo = tipoChamada;

            let chamado;

            const concluiu = await comBotao(painelBtnChamar, async function () {

                try {

                    chamado = await api(
                        tipo === "triagem"
                            ? "/fila-triagem/chamar"
                            : "/fila-atendimento/chamar",
                        { metodo: "POST" }
                    );

                    return true;

                } catch (erro) {

                    alert(mensagemErro("chamar o próximo paciente", erro));

                    return false;

                }

            });

            if (!concluiu) {

                return;

            }

            if (!chamado) {

                alert(
                    tipo === "triagem"
                        ? "Não há pacientes aguardando triagem."
                        : "Não há pacientes aguardando atendimento."
                );

            }

            // Mostra a chamada na hora, sem esperar o próximo ciclo

            atualizarPainel();

        }
    );


    // RECHAMAR

    if (painelBtnRechamar) {

        painelBtnRechamar.addEventListener(
            "click",
            async function () {

                let repetida;

                const concluiu = await comBotao(painelBtnRechamar, async function () {

                    try {

                        repetida = await api("/painel/rechamar", { metodo: "POST" });

                        return true;

                    } catch (erro) {

                        alert(mensagemErro("rechamar o paciente", erro));

                        return false;

                    }

                });

                if (!concluiu) {

                    return;

                }

                if (!repetida) {

                    alert("Nenhum paciente foi chamado ainda.");

                }

                atualizarPainel();

            }
        );

    }


    // CONSULTA O PAINEL

    async function carregarPainel() {

        const painel = await api("/painel");

        if (painelResumoFilas) {

            painelResumoFilas.textContent =
                "Na fila: " + painel.aguardandoTriagem + " para triagem e " +
                painel.aguardandoAtendimento + " para consulta.";

        }

        desenharAnteriores(painel.anteriores || []);

        const ultima = painel.ultima;

        // id + horário: se o servidor reiniciar, os ids recomeçam do 1
        const id = ultima ? ultima.id + "|" + ultima.horario : null;

        if (id === ultimoIdMostrado) {

            return;

        }

        // Na primeira carga só mostra; depois, cada id novo é anunciado

        const anunciar = ultimoIdMostrado !== undefined && ultima !== null;

        ultimoIdMostrado = id;

        if (!ultima) {

            limparPainel();

            return;

        }

        mostrarChamada(ultima, anunciar);

    }

    // atualizarPainel() é usado depois de chamar/rechamar
    // (a função de atualização só existe depois que a página iniciou)

    let executarPainel = null;

    inicioPagina.then(
        function () {

            executarPainel = atualizarSempre(carregarPainel, INTERVALO_PAINEL);

        }
    );

    function atualizarPainel() {

        if (executarPainel) {

            executarPainel();

        }

    }


    // MOSTRA A CHAMADA

    function mostrarChamada(chamada, anunciar) {

        painelSenha.textContent = chamada.codigo;

        painelNome.textContent = chamada.nome || "";

        if (chamada.tipo === "triagem") {

            painelStatus.textContent = "PACIENTE CHAMADO PARA TRIAGEM";

            painelDestino.textContent = "TRIAGEM";

        } else {

            painelStatus.textContent = "PACIENTE CHAMADO PARA CONSULTA";

            painelDestino.textContent = chamada.destino || "Consultório";

        }

        if (!anunciar) {

            return;

        }

        falarChamada(chamada);

        if (painelTv) {

            painelTv.classList.remove("chamada-animada");

            void painelTv.offsetWidth;

            painelTv.classList.add("chamada-animada");

        }

    }

    function desenharAnteriores(anteriores) {

        if (!painelAnteriores) {

            return;

        }

        const chave = JSON.stringify(anteriores);

        if (chave === chaveAnteriores) {

            return;

        }

        chaveAnteriores = chave;

        if (anteriores.length === 0) {

            painelAnteriores.innerHTML =
                '<li class="painel-anteriores-vazio">Nenhuma chamada anterior</li>';

            return;

        }

        painelAnteriores.innerHTML =
            anteriores.map(
                function (chamada) {

                    return `
                        <li>
                            <strong>${escaparHTML(chamada.codigo)}</strong>
                            <span>${escaparHTML(chamada.nome)}</span>
                            <em>${escaparHTML(chamada.tipo === "triagem" ? "Triagem" : chamada.destino)}</em>
                        </li>
                    `;

                }
            ).join("");

    }


    // LIMPA O PAINEL

    function limparPainel() {

        painelSenha.textContent = "---";

        painelNome.textContent = "Aguardando chamada";

        painelStatus.textContent = "Aguardando chamada";

        painelDestino.textContent = "Aguarde sua chamada";

    }


    // CHAMADA POR VOZ
    // O navegador pode bloquear a voz até alguém clicar na página.

    function falarChamada(chamada) {

        if (!("speechSynthesis" in window)) {

            return;

        }

        window.speechSynthesis.cancel();

        const destino =
            chamada.tipo === "triagem"
                ? "Dirija-se à triagem."
                : "Dirija-se à " + (chamada.destino || "consulta") + ".";

        const fala =
            new SpeechSynthesisUtterance(
                "Senha " + chamada.codigo + ". " + (chamada.nome || "") + ". " + destino
            );

        fala.lang = "pt-BR";

        fala.rate = 0.9;

        fala.pitch = 1;

        window.speechSynthesis.speak(fala);

    }


    // TELA CHEIA

    if (painelBtnTelaCheia && painelTv) {

        painelBtnTelaCheia.addEventListener(
            "click",
            async function (event) {

                event.preventDefault();

                event.stopPropagation();

                try {

                    if (!document.fullscreenElement) {

                        await painelTv.requestFullscreen();

                    } else {

                        await document.exitFullscreen();

                    }

                } catch (erro) {

                    console.warn("Tela cheia indisponível:", erro);

                }

            }
        );

    }

    // Atualiza o ícone da tela cheia

    document.addEventListener(
        "fullscreenchange",
        function () {

            if (!painelBtnTelaCheia) {

                return;

            }

            if (document.fullscreenElement) {

                painelBtnTelaCheia.innerHTML = '<i class="bi bi-fullscreen-exit"></i>';

                painelBtnTelaCheia.title = "Sair da tela cheia";

            } else {

                painelBtnTelaCheia.innerHTML = '<i class="bi bi-arrows-fullscreen"></i>';

                painelBtnTelaCheia.title = "Aumentar tela";

            }

        }
    );

}
