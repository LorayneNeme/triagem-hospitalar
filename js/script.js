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

// GET /api/pacientes reaproveitado por um instante: o início da página e o primeiro
// carregamento da tela pedem a mesma lista quase ao mesmo tempo.
const VALIDADE_LISTA_PACIENTES = 1000;

let listaPacientesCache = null;

// Faz o pedido e devolve o JSON da resposta.
// 204 (fila vazia) devolve null. Erros viram ErroApi com a mensagem do servidor.

function api(caminho, opcoes) {

    const metodo = (opcoes && opcoes.metodo) || "GET";

    if (metodo !== "GET") {

        // Qualquer alteração invalida a lista guardada
        listaPacientesCache = null;

        return pedirApi(caminho, opcoes);

    }

    if (caminho !== "/pacientes") {

        return pedirApi(caminho, opcoes);

    }

    if (listaPacientesCache && Date.now() - listaPacientesCache.inicio < VALIDADE_LISTA_PACIENTES) {

        return listaPacientesCache.promessa;

    }

    const item = { inicio: Date.now(), promessa: pedirApi(caminho, opcoes) };

    listaPacientesCache = item;

    // Erro não fica guardado
    item.promessa.catch(function () {

        if (listaPacientesCache === item) listaPacientesCache = null;

    });

    return item.promessa;

}

async function pedirApi(caminho, opcoes) {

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

        return erro.message;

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

    historicoGuardado = null;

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

        const emergencia = document.getElementById("emergencia");
        const ehEmergencia = Boolean(emergencia && emergencia.checked);

        if (
            ehEmergencia &&
            !window.confirm("Confirmar EMERGÊNCIA? O paciente será classificado como Vermelho sem passar pela triagem.")
        ) {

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
                        queixa: queixa,
                        preferencial: document.getElementById("preferencial").checked,
                        emergencia: ehEmergencia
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

                const avisoEmergencia = document.getElementById("avisoEmergencia");

                if (avisoEmergencia) avisoEmergencia.style.display = ehEmergencia ? "block" : "none";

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

// Quem ainda não tem cor: na fila de triagem ou já chamado ("Em triagem")
function aguardaClassificacao(paciente) {

    return Boolean(
        paciente &&
        (paciente.status === "Aguardando triagem" || paciente.status === "Em triagem")
    );

}

function valorCampo(id) {

    const campo = document.getElementById(id);

    return campo ? campo.value : "";

}

// O que ainda falta para confirmar (vazio quando está tudo preenchido)
function faltaParaConfirmar() {

    const falta = [];

    if (!prioridadeSelecionada) falta.push("a classificação de risco");
    if (!valorCampo("especialidade")) falta.push("a especialidade");

    return falta;

}

function podeConfirmar() {

    return Boolean(
        aguardaClassificacao(pacienteTriagem) &&
        faltaParaConfirmar().length === 0
    );

}

// Habilita o botão e explica o que falta
function atualizarBotaoConfirmar() {

    if (!btnConfirmar) return;

    btnConfirmar.disabled = !podeConfirmar();

    const aviso = document.getElementById("avisoConfirmar");

    if (!aviso) return;

    const falta = faltaParaConfirmar();

    if (!aguardaClassificacao(pacienteTriagem) || falta.length === 0) {

        aviso.textContent = "";

        aviso.hidden = true;

        return;

    }

    const lista = falta.length === 1
        ? falta[0]
        : falta.slice(0, -1).join(", ") + " e " + falta[falta.length - 1];

    aviso.textContent = "Para confirmar, selecione " + lista + ".";

    aviso.hidden = false;

}

function textoIdade(idade) {

    return idade + (Number(idade) === 1 ? " ano" : " anos");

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

                            item.setAttribute("aria-pressed", "false");

                            // Troca o <i> inteiro: o icones.js só converte elementos novos
                            const radio = item.querySelector(".risk-radio");

                            if (radio) {

                                radio.innerHTML = '<i class="bi bi-circle"></i>';

                            }

                        }
                    );

                    // Seleciona o card

                    card.classList.add("selected");

                    card.setAttribute("aria-pressed", "true");

                    const radioSelecionado = card.querySelector(".risk-radio");

                    if (radioSelecionado) {

                        radioSelecionado.innerHTML = '<i class="bi bi-check-circle-fill"></i>';

                    }

                    prioridadeSelecionada = card.dataset.priority;

                    atualizarBotaoConfirmar();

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
            " · " + textoIdade(pacienteTriagem.idade);

        if (pacienteTriagem.queixa) {

            texto += " · Queixa: " + pacienteTriagem.queixa;

        }

        if (!aguardaClassificacao(pacienteTriagem)) {

            texto +=
                ". Já classificado (" +
                (pacienteTriagem.prioridade || "sem cor") +
                ", " + pacienteTriagem.status.toLowerCase() + ").";

        }

        mostrarPacienteTriagem(texto);

        atualizarBotaoConfirmar();

        if (aguardaClassificacao(pacienteTriagem) && pacienteTriagem.queixa) {

            carregarSugestao(pacienteTriagem.queixa, pacienteTriagem.idade);

        }

    }

    // SUGESTÃO DE COR E ESPECIALIDADE PELA QUEIXA (GET /api/recomendacao)

    async function carregarSugestao(queixa, idade) {

        const bloco = document.getElementById("sugestaoTriagem");

        if (!bloco) return;

        let sugestao;

        try {

            const parametros = new URLSearchParams({ queixa: queixa });

            if (idade !== undefined && idade !== null) parametros.set("idade", idade);

            // Sinais vitais preenchidos também entram na sugestão (vazio = não medido)
            const sinais = lerSinaisVitais();
            Object.keys(sinais).forEach(function (campo) { parametros.set(campo, sinais[campo]); });

            sugestao = await api("/recomendacao?" + parametros.toString());

        } catch (erro) {

            return; // sem sugestão a triagem continua normal

        }

        if (!sugestao) return;

        const cor = document.getElementById("sugestaoCor");
        cor.textContent = sugestao.cor;
        cor.className = "sugestao-cor cor-" + String(sugestao.cor).toLowerCase();

        document.getElementById("sugestaoEspecialidade").textContent = sugestao.especialidade;


        document.getElementById("btnAplicarSugestao").onclick = function () {

            const card = document.querySelector('.risk-card[data-priority="' + sugestao.cor + '"]');

            if (card) card.click();

            const select = document.getElementById("especialidade");

            if (select) {

                const opcao = Array.from(select.options).find(function (item) {
                    return item.value === sugestao.especialidade || item.textContent.trim() === sugestao.especialidade;
                });

                if (opcao) {

                    select.value = opcao.value;
                    select.dispatchEvent(new Event("change", { bubbles: true }));

                }

            }

        };

        bloco.hidden = false;

    }

    ["especialidade"].forEach(function (id) {

        const campo = document.getElementById(id);

        if (campo) campo.addEventListener("change", atualizarBotaoConfirmar);

    });

    // Sinais vitais: recarrega a sugestão quando mudam (com uma pequena espera enquanto digita)
    let esperaSinais = null;

    document.querySelectorAll(".sinal-vital").forEach(function (campo) {

        campo.addEventListener("input", function () {

            clearTimeout(esperaSinais);

            esperaSinais = setTimeout(function () {

                if (pacienteTriagem && aguardaClassificacao(pacienteTriagem) && pacienteTriagem.queixa) {

                    carregarSugestao(pacienteTriagem.queixa, pacienteTriagem.idade);

                }

            }, 400);

        });

    });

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
            const observacao = document.getElementById("observacao").value.trim();

            if (!especialidade) {

                alert("Erro: selecione a especialidade.");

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
                                observacao: observacao,
                                ...lerSinaisVitais()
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

                atualizarBotaoConfirmar();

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
                (classificado.posicao
                    ? "\n\nPosição na fila de atendimento: " + classificado.posicao + "º"
                    : "")
            );

            window.location.href = "fila-triagem.html";

        }
    );

}


// SINAIS VITAIS (triagem.html): só os campos preenchidos, com os nomes da API

function lerSinaisVitais() {

    const sinais = {};

    ["pressaoSistolica", "saturacao", "temperatura", "frequenciaCardiaca"].forEach(function (id) {

        const campo = document.getElementById(id);

        if (campo && campo.value.trim() !== "") sinais[id] = campo.value.trim();

    });

    return sinais;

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

            } else if (botao.dataset.acao === "retirar") {

                retirarDaTriagem(botao, codigo, botao.getAttribute("data-nome"));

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

function botaoRetirar(paciente) {

    return `
        <button
            type="button"
            class="btn-remover"
            data-acao="retirar"
            data-codigo="${escaparHTML(paciente.codigo)}"
            data-nome="${escaparHTML(paciente.nome)}"
            title="Retirar ${escaparHTML(paciente.codigo)} da fila de triagem"
            aria-label="Retirar ${escaparHTML(paciente.codigo)} da fila de triagem">
            <i class="bi bi-trash3"></i>
        </button>
    `;

}

// Retira o paciente da fila de triagem (desistiu ou foi cadastrado por engano):
// DELETE remove da ArrayDeque e do LinkedHashMap no servidor

async function retirarDaTriagem(botao, codigo, nome) {

    await retirarPaciente(botao, codigo, nome, "triagem");

    // Redesenha na hora, sem esperar o ciclo de 4 s
    ultimaFilaTriagem = null;

    carregarFilaTriagem();

}

// Retira da fila de atendimento (dashboard): quem já foi classificado e ainda não foi chamado.
// DELETE remove da fila de atendimento (heap, árvore ou lista) e do LinkedHashMap no servidor

async function retirarDaFilaAtendimento(botao) {

    await retirarPaciente(
        botao,
        botao.getAttribute("data-codigo"),
        botao.getAttribute("data-nome"),
        "atendimento"
    );

    chaveListaAtendimento = null;

    atualizarDashboard();

}

// Confirma e faz o DELETE. Devolve true se o paciente saiu.

async function retirarPaciente(botao, codigo, nome, fila) {

    const confirmou = confirm(
        "Retirar " + codigo + " (" + (nome || "sem nome") + ") da fila de " + fila + "?\n\n" +
        "O cadastro é apagado e a senha não será chamada."
    );

    if (!confirmou) {

        return false;

    }

    return await comBotao(botao, async function () {

        try {

            await api("/pacientes/" + encodeURIComponent(codigo), { metodo: "DELETE" });

            return true;

        } catch (erro) {

            alert(mensagemErro("retirar o paciente", erro));

            return false;

        }

    });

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

                return paciente.status === "Em triagem";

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
                            <h3>${escaparHTML(paciente.nome)}${paciente.preferencial ? ' <span class="badge text-bg-info">Preferencial</span>' : ""}</h3>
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
                            ${botaoRetirar(paciente)}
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
                                title="Abre a triagem deste paciente sem chamar no painel">
                                <i class="bi bi-play-fill"></i>
                                Triagem fora da ordem
                            </button>
                        `;

                return `
                    <div class="patient-card">

                        <div class="patient-code">
                            <span>${escaparHTML(paciente.posicao || indice + 1)}º · Senha</span>
                            <strong>${escaparHTML(paciente.codigo)}</strong>
                        </div>

                        <div class="patient-info">
                            <h3>${escaparHTML(paciente.nome)}${paciente.preferencial ? ' <span class="badge text-bg-info">Preferencial</span>' : ""}</h3>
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
                            ${botaoRetirar(paciente)}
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

        listaAtendimento.addEventListener(
            "click",
            function (evento) {

                const botao = evento.target.closest("button[data-acao='retirar']");

                if (botao) {

                    retirarDaFilaAtendimento(botao);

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

    // Motivo obrigatório (a API devolve 400 sem ele); responsável opcional

    const motivo = (window.prompt("Motivo da reclassificação (" + anterior + " → " + nova + "):") || "").trim();

    if (!motivo) {

        seletor.value = anterior;

        alert("Reclassificação cancelada: informe o motivo.");

        return;

    }

    const responsavel = (window.prompt("Responsável pela alteração (opcional):") || "").trim();

    await comBotao(seletor, async function () {

        try {

            const paciente = await api(
                "/pacientes/" + encodeURIComponent(codigo) + "/prioridade",
                { metodo: "PUT", corpo: { prioridade: nova, motivo: motivo, responsavel: responsavel } }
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

// O histórico só muda no novo dia: busca uma vez e guarda.
let historicoGuardado = null;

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
            historicoGuardado ? Promise.resolve(historicoGuardado) : api("/historico")
        ]);

        estatisticas = respostas[0];

        pacientes = respostas[1] || [];

        filaAtendimento = respostas[2] || [];

        historico = respostas[3] || [];

        historicoGuardado = historico;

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

    // Consultas finalizadas: status "Atendido"
    totalPacientes.textContent = estatisticas.finalizados;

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

    // Uma fila por especialidade: agrupa pela sala que vai chamar (sem sala própria → Clínico Geral)
    const SALA_POR_ESPECIALIDADE = {
        "Clínico Geral": "Sala 01", "Pediatria": "Sala 02", "Odontologia": "Sala 03",
        "Ortopedia": "Sala 04", "Cardiologia": "Sala 05", "Ginecologia": "Sala 06"
    };
    const grupos = {};
    fila.forEach(function (paciente) {
        const esp = SALA_POR_ESPECIALIDADE[paciente.especialidade] ? paciente.especialidade : "Clínico Geral";
        (grupos[esp] = grupos[esp] || []).push(paciente);
    });
    const ordemGrupos = Object.keys(SALA_POR_ESPECIALIDADE).filter(function (esp) { return grupos[esp]; });

    listaAtendimento.innerHTML = ordemGrupos.map(function (esp) {
        const doGrupo = grupos[esp];
        return `<div class="grupo-especialidade">
                    <div class="grupo-especialidade-titulo">
                        <span class="grupo-sala">${SALA_POR_ESPECIALIDADE[esp]}</span>
                        <strong>${escaparHTML(esp)}</strong>
                        <span class="grupo-contagem">${doGrupo.length} ${doGrupo.length === 1 ? "aguardando" : "aguardando"}</span>
                    </div>
                    ${desenharPacientesAtendimento(doGrupo)}
                </div>`;
    }).join("");

}

const SALAS_COM_ESPECIALIDADE = new Set(["Clínico Geral", "Pediatria", "Odontologia", "Ortopedia", "Cardiologia", "Ginecologia"]);

function desenharPacientesAtendimento(fila) {

    return fila.map(
            function (paciente, indice) {

                const opcoes =
                    CORES.map(
                        function (cor) {

                            return `<option value="${cor}"${cor === paciente.prioridade ? " selected" : ""}>${cor}</option>`;

                        }
                    ).join("");

                // Vermelho e Laranja também podem ser chamados pela sala de Emergência
                const local = (paciente.prioridade === "Vermelho" || paciente.prioridade === "Laranja")
                    ? "Também na Emergência"
                    : (paciente.especialidade === "Clínico Geral" || SALAS_COM_ESPECIALIDADE.has(paciente.especialidade) ? "" : paciente.especialidade || "");

                // Regra 1: passou do tempo máximo da cor (Manchester). Só avisa; a ordem não muda.
                const reavaliar = paciente.atrasado
                    ? ` <span class="badge text-bg-danger badge-reavaliar" title="Acima do tempo máximo de ${escaparHTML(paciente.tempoMaximoMinutos)} min da cor">Reavaliar · +${escaparHTML(paciente.minutosAlemDoLimite)} min</span>`
                    : "";

                // Regra 4: histórico de reclassificações (no máximo 3)
                const historico = (paciente.reclassificacoes || []).length
                    ? `<small class="historico-reclassificacao">Reclassificações: ${
                        paciente.reclassificacoes.map(function (r) {
                            return escaparHTML(formatarHorario(r.horario) + " " + r.anterior + " → " + r.nova + ": " + r.motivo
                                + (r.responsavel ? " (" + r.responsavel + ")" : ""));
                        }).join("; ")
                    }</small>`
                    : "";

                return `
                    <div class="dashboard-patient${paciente.atrasado ? " atrasado" : ""}">

                        <div class="dashboard-patient-code">
                            ${escaparHTML(paciente.codigo)}
                        </div>

                        <div class="dashboard-patient-info">
                            <strong>${indice + 1}º · ${escaparHTML(paciente.nome)}${paciente.preferencial ? ' <span class="badge text-bg-info">Preferencial</span>' : ""}${reavaliar}</strong>
                            <span>
                                Chegada ${formatarHorario(paciente.horarioChegada)} ·
                                Queixa: ${escaparHTML(paciente.queixa)}
                            </span>
                            ${historico}
                        </div>

                        <div class="dashboard-patient-priority" data-cor="${escaparHTML(paciente.prioridade)}">
                            ${escaparHTML(paciente.prioridade)}
                        </div>

                        <div class="dashboard-patient-specialty">
                            ${escaparHTML(local)}
                        </div>

                        <div class="dashboard-patient-acoes">
                            <select
                                class="form-select form-select-sm seletor-prioridade"
                                data-codigo="${escaparHTML(paciente.codigo)}"
                                data-atual="${escaparHTML(paciente.prioridade)}"
                                aria-label="Alterar prioridade de ${escaparHTML(paciente.codigo)}"
                                title="Alterar prioridade">
                                ${opcoes}
                            </select>
                            <button
                                type="button"
                                class="btn-remover"
                                data-acao="retirar"
                                data-codigo="${escaparHTML(paciente.codigo)}"
                                data-nome="${escaparHTML(paciente.nome)}"
                                title="Retirar ${escaparHTML(paciente.codigo)} da fila de atendimento"
                                aria-label="Retirar ${escaparHTML(paciente.codigo)} da fila de atendimento">
                                <i class="bi bi-trash3"></i>
                            </button>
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

        diaHoje.total += estatisticas.finalizados;

    } else {

        dias.push({ data: hoje, total: estatisticas.finalizados });

    }

    dias.sort(function (a, b) { return a.data.localeCompare(b.data); });

    atualizarIndicadores(estatisticas, resumoHoje, dias);

    // Risco, queixas e faixa etária são HTML: desenham mesmo sem o Chart.js
    desenharGraficosHtml(estatisticas, resumoHoje);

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

}

// GRÁFICOS EM HTML: risco, queixas e faixa etária.
// Não dependem do Chart.js. Barras finas, valor na ponta e dica ao passar o
// mouse ou focar com o teclado. Só refazem o DOM quando as categorias mudam;
// nos outros casos só trocam os tamanhos, e a transição do CSS anima.

function desenharGraficosHtml(estatisticas, resumoHoje) {

    const porCor = estatisticas.porCor || {};

    desenharBarras("graficoRisco", {
        itens: CORES.map(function (cor) {
            return { chave: cor, rotulo: cor, valor: Number(porCor[cor]) || 0, cor: cor };
        }),
        referencia: "dos classificados",
        vazio: {
            icone: "bi-bar-chart-steps",
            titulo: "Nenhuma classificação ainda",
            texto: "As cores aparecem aqui assim que a triagem classificar o primeiro paciente."
        }
    });

    // Até 5 queixas; se houver mais, as menores viram "Outras"
    const queixas =
        Object.entries(resumoHoje.queixas)
            .sort(function (a, b) { return b[1] - a[1] || a[0].localeCompare(b[0]); });

    const principais = queixas.length > 5 ? queixas.slice(0, 4) : queixas;

    const itensQueixas = principais.map(function (item) {
        return { chave: "q:" + item[0], rotulo: item[0], valor: item[1] };
    });

    if (queixas.length > 5) {

        itensQueixas.push({
            chave: "outras",
            rotulo: "Outras (" + (queixas.length - 4) + ")",
            valor: queixas.slice(4).reduce(function (total, item) { return total + item[1]; }, 0),
            outras: true
        });

    }

    desenharBarras("graficoQueixas", {
        itens: itensQueixas,
        referencia: "dos pacientes de hoje",
        vazio: {
            icone: "bi-chat-left-text",
            titulo: "Nenhuma queixa registrada",
            texto: "As queixas mais comuns do dia aparecem aqui depois dos primeiros cadastros."
        }
    });

    // "Outras" clicável: lista as queixas agrupadas
    const graficoQueixas = document.getElementById("graficoQueixas");
    const anterior = graficoQueixas && graficoQueixas.querySelector(".outras-queixas");
    const estavaAberto = anterior ? anterior.open : false;
    if (anterior) anterior.remove();
    if (graficoQueixas && queixas.length > 5) {
        const detalhes = criarElemento("details", "outras-queixas");
        detalhes.appendChild(criarElemento("summary", "", "Ver as outras " + (queixas.length - 4) + " queixas"));
        const lista = criarElemento("ul", "");
        queixas.slice(4).forEach(function (item) {
            const li = criarElemento("li", "");
            li.appendChild(criarElemento("span", "", item[0]));
            li.appendChild(criarElemento("strong", "", String(item[1])));
            lista.appendChild(li);
        });
        detalhes.appendChild(lista);
        detalhes.open = estavaAberto;
        graficoQueixas.appendChild(detalhes);
    }

    desenharColunas("graficoIdade", {
        itens: Object.keys(resumoHoje.idades).map(function (faixa) {
            return { chave: faixa, rotulo: faixa, valor: resumoHoje.idades[faixa] };
        }),
        sufixo: " anos",
        vazio: {
            icone: "bi-people",
            titulo: "Sem pacientes hoje",
            texto: "A distribuição por idade aparece quando houver pacientes cadastrados."
        }
    });

}

function textoPacientes(quantidade) {

    return quantidade + (quantidade === 1 ? " paciente" : " pacientes");

}

function textoPercentual(parte, total) {

    return total > 0 ? Math.round((parte / total) * 100) + "%" : "0%";

}

// Cria um elemento com classe e, opcionalmente, texto (sempre via textContent)

function criarElemento(tag, classe, texto) {

    const elemento = document.createElement(tag);

    if (classe) {

        elemento.className = classe;

    }

    if (texto !== undefined) {

        elemento.textContent = texto;

    }

    return elemento;

}

// Prepara o alvo do gráfico: uma área de conteúdo e uma dica (tooltip) única

function prepararAlvoGrafico(alvo) {

    if (alvo.conteudo) {

        return alvo.conteudo;

    }

    const conteudo = criarElemento("div", "grafico-conteudo");

    const dica = criarElemento("div", "grafico-dica");

    dica.setAttribute("aria-hidden", "true");

    dica.append(criarElemento("strong"), criarElemento("span"));

    alvo.append(conteudo, dica);

    function mostrar(marca) {

        const barra = marca.querySelector(".grafico-barra");

        dica.firstChild.textContent = marca.dataset.dicaValor;

        dica.lastChild.textContent = marca.dataset.dicaRotulo;

        dica.style.setProperty("--chave", barra ? getComputedStyle(barra).backgroundColor : "transparent");

        // Acima da ponta da barra (horizontal) ou do topo da coluna, sem sair do cartão

        const caixaAlvo = alvo.getBoundingClientRect();

        const caixaMarca = (barra && barra.offsetWidth > 0 ? barra : marca).getBoundingClientRect();

        const horizontal = marca.classList.contains("barras-linha");

        const largura = dica.offsetWidth;

        let x = horizontal
            ? caixaMarca.right - caixaAlvo.left
            : caixaMarca.left + caixaMarca.width / 2 - caixaAlvo.left;

        x = Math.min(Math.max(x, largura / 2), caixaAlvo.width - largura / 2);

        dica.style.left = x + "px";

        dica.style.top = (caixaMarca.top - caixaAlvo.top - 8) + "px";

        dica.classList.add("visivel");

    }

    function esconder() {

        dica.classList.remove("visivel");

    }

    alvo.addEventListener("pointerover", function (evento) {

        const marca = evento.target.closest("[data-dica-valor]");

        if (marca && alvo.contains(marca)) {

            mostrar(marca);

        }

    });

    alvo.addEventListener("pointerleave", esconder);

    alvo.addEventListener("focusin", function (evento) {

        if (evento.target.dataset && evento.target.dataset.dicaValor) {

            mostrar(evento.target);

        }

    });

    alvo.addEventListener("focusout", esconder);

    // Quando o conteúdo é refeito, a marca apontada some: a dica some junto
    alvo.esconderDica = esconder;

    alvo.conteudo = conteudo;

    return conteudo;

}

// Estado vazio: barras fantasmas ao fundo e uma mensagem curta por cima

function desenharVazio(alvo, conteudo, vazio, tipo) {

    if (alvo.dataset.assinatura === "vazio") {

        return;

    }

    alvo.dataset.assinatura = "vazio";

    const caixa = criarElemento("div", "grafico-vazio grafico-vazio-" + tipo);

    const fantasma = criarElemento("div", "grafico-vazio-fantasma");

    fantasma.setAttribute("aria-hidden", "true");

    [0.82, 0.58, 0.7, 0.4, 0.26].forEach(function (fracao) {

        const barra = criarElemento("span");

        barra.style.setProperty("--f", fracao);

        fantasma.appendChild(barra);

    });

    const mensagem = criarElemento("div", "grafico-vazio-mensagem");

    const icone = criarElemento("i", "bi " + vazio.icone);

    icone.setAttribute("aria-hidden", "true");

    mensagem.append(icone, criarElemento("strong", "", vazio.titulo), criarElemento("p", "", vazio.texto));

    caixa.append(fantasma, mensagem);

    alvo.esconderDica();

    conteudo.replaceChildren(caixa);

}

// Barras horizontais: nome em cima, barra fina embaixo com o valor na ponta

function desenharBarras(id, opcoes) {

    const alvo = document.getElementById(id);

    if (!alvo) {

        return;

    }

    const conteudo = prepararAlvoGrafico(alvo);

    const itens = opcoes.itens;

    const total = itens.reduce(function (soma, item) { return soma + item.valor; }, 0);

    const maximo = Math.max.apply(null, itens.map(function (item) { return item.valor; }).concat(0));

    if (maximo === 0) {

        desenharVazio(alvo, conteudo, opcoes.vazio, "barras");

        return;

    }

    const assinatura = "barras|" + itens.map(function (item) { return item.chave; }).join("|");

    if (alvo.dataset.assinatura !== assinatura) {

        alvo.dataset.assinatura = assinatura;

        const lista = criarElemento("ol", "barras-lista");

        itens.forEach(function (item) {

            const linha = criarElemento("li", "barras-linha" + (item.outras ? " barras-outras" : ""));

            linha.tabIndex = 0;

            if (item.cor) {

                linha.dataset.cor = item.cor;

            }

            const nome = criarElemento("span", "barras-nome");

            if (item.cor) {

                nome.appendChild(criarElemento("i", "barras-marca"));

            }

            nome.appendChild(criarElemento("span", "", item.rotulo));

            nome.lastChild.title = item.rotulo;

            const trilho = criarElemento("span", "barras-trilho");

            trilho.append(criarElemento("span", "grafico-barra barra-h"), criarElemento("span", "barras-valor"));

            linha.append(nome, trilho);

            lista.appendChild(linha);

        });

        alvo.esconderDica();

        conteudo.replaceChildren(lista);

    }

    const linhas = conteudo.querySelectorAll(".barras-linha");

    itens.forEach(function (item, indice) {

        const linha = linhas[indice];

        const percentual = textoPercentual(item.valor, total);

        linha.querySelector(".grafico-barra").style.setProperty("--fracao", item.valor / maximo);

        linha.querySelector(".barras-valor").textContent = item.valor;

        linha.classList.toggle("barras-zero", item.valor === 0);

        linha.dataset.dicaValor = textoPacientes(item.valor);

        linha.dataset.dicaRotulo = item.rotulo + " · " + percentual + " " + opcoes.referencia;

        linha.setAttribute("aria-label", item.rotulo + ": " + textoPacientes(item.valor) + ", " + percentual);

    });

}

// Passo inteiro "redondo" para o eixo, com no máximo 4 divisões

function passoEixo(maximo) {

    const candidatos = [1, 2, 5, 10, 20, 25, 50, 100, 200, 250, 500, 1000];

    for (let i = 0; i < candidatos.length; i++) {

        if (Math.ceil(maximo / candidatos[i]) <= 4) {

            return candidatos[i];

        }

    }

    return Math.ceil(maximo / 4);

}

// Colunas verticais com eixo de inteiros, grade discreta e só o maior valor rotulado

function desenharColunas(id, opcoes) {

    const alvo = document.getElementById(id);

    if (!alvo) {

        return;

    }

    const conteudo = prepararAlvoGrafico(alvo);

    const itens = opcoes.itens;

    const total = itens.reduce(function (soma, item) { return soma + item.valor; }, 0);

    const maximo = Math.max.apply(null, itens.map(function (item) { return item.valor; }).concat(0));

    if (maximo === 0) {

        desenharVazio(alvo, conteudo, opcoes.vazio, "colunas");

        return;

    }

    const passo = passoEixo(maximo);

    const topo = Math.ceil(maximo / passo) * passo;

    const assinatura = "colunas|" + topo + "|" + itens.map(function (item) { return item.chave; }).join("|");

    if (alvo.dataset.assinatura !== assinatura) {

        alvo.dataset.assinatura = assinatura;

        const grafico = criarElemento("div", "colunas");

        const eixo = criarElemento("div", "colunas-eixo");

        eixo.setAttribute("aria-hidden", "true");

        const plot = criarElemento("div", "colunas-plot");

        for (let valor = 0; valor <= topo; valor += passo) {

            const posicao = (valor / topo) * 100 + "%";

            const marca = criarElemento("span", "", String(valor));

            marca.style.setProperty("--pos", posicao);

            eixo.appendChild(marca);

            const linha = criarElemento("span", "colunas-grade" + (valor === 0 ? " colunas-base" : ""));

            linha.style.setProperty("--pos", posicao);

            plot.appendChild(linha);

        }

        const vagas = criarElemento("div", "colunas-vagas");

        const rotulos = criarElemento("div", "colunas-rotulos");

        rotulos.setAttribute("aria-hidden", "true");

        itens.forEach(function (item) {

            const vaga = criarElemento("div", "coluna-vaga");

            vaga.tabIndex = 0;

            vaga.append(criarElemento("span", "grafico-barra barra-v"), criarElemento("span", "coluna-valor"));

            vagas.appendChild(vaga);

            rotulos.appendChild(criarElemento("span", "", item.rotulo));

        });

        plot.appendChild(vagas);

        grafico.append(eixo, plot, rotulos);

        alvo.esconderDica();

        conteudo.replaceChildren(grafico);

    }

    const vagas = conteudo.querySelectorAll(".coluna-vaga");

    itens.forEach(function (item, indice) {

        const vaga = vagas[indice];

        const percentual = textoPercentual(item.valor, total);

        vaga.style.setProperty("--fracao", item.valor / topo);

        vaga.querySelector(".coluna-valor").textContent = item.valor;

        // Rótulo direto só no maior valor; os outros ficam no eixo e na dica

        vaga.classList.toggle("coluna-destaque", item.valor === maximo);

        vaga.dataset.dicaValor = textoPacientes(item.valor);

        vaga.dataset.dicaRotulo = item.rotulo + opcoes.sufixo + " · " + percentual + " do dia";

        vaga.setAttribute("aria-label", item.rotulo + opcoes.sufixo + ": " + textoPacientes(item.valor) + ", " + percentual);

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
const painelProximo = document.getElementById("proximoChamada");
const painelProximoTexto = document.getElementById("proximoChamadaTexto");
const painelTextoChamar = document.getElementById("textoBtnChamar");
const painelBlocoSala = document.getElementById("blocoSalaChamada");
const painelSala = document.getElementById("salaChamada");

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

        if (painelBlocoSala) painelBlocoSala.hidden = tipo !== "consulta";

        try {

            localStorage.setItem("painelTipoChamada", tipo);

        } catch (erro) {

            // Sem localStorage: a escolha vale só nesta página

        }

    }

    escolherTipo(tipoChamada);

    if (painelSala) {

        painelSala.addEventListener("change", function () {

            try { localStorage.setItem("painelSala", painelSala.value); } catch (erro) { /* só nesta página */ }

            carregarProximo();

        });

    }

    // Trocar o tipo já mostra o próximo da outra fila, sem esperar o ciclo de 2 s

    painelBtnTriagem.addEventListener("click", function () { escolherTipo("triagem"); atualizarPainel(); });

    painelBtnConsulta.addEventListener("click", function () { escolherTipo("consulta"); atualizarPainel(); });


    // CHAMAR PRÓXIMO

    painelBtnChamar.addEventListener(
        "click",
        async function () {

            const tipo = tipoChamada;

            let chamado;

            // Consulta precisa de sala escolhida (o seletor carrega com a página)
            if (tipo !== "triagem" && painelSala && !painelSala.value) {

                alert("Aguarde carregar as salas e escolha uma.");

                return;

            }

            const concluiu = await comBotao(painelBtnChamar, async function () {

                try {

                    chamado = await api(
                        tipo === "triagem"
                            ? "/fila-triagem/chamar"
                            : "/fila-atendimento/chamar",
                        tipo === "triagem" || !painelSala || !painelSala.value
                            ? { metodo: "POST" }
                            : { metodo: "POST", corpo: { sala: painelSala.value } }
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
                        : "Ninguém aguardando para esta sala."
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

    // Mostra quem o botão Chamar vai chamar: o primeiro da fila de triagem (ArrayDeque,
    // ordem de chegada) ou o topo da fila de atendimento (heap, peek sem remover)

    async function carregarProximo() {

        if (!painelProximoTexto) {

            return;

        }

        const tipo = tipoChamada;

        let proximo = null;

        if (tipo === "triagem") {

            const fila = await api("/fila-triagem");

            proximo = fila && fila.length ? fila[0] : null;

        } else {

            // Fila da especialidade da sala escolhida; a Emergência só chama Vermelho e Laranja
            const salas = await api("/salas") || [];

            if (painelSala && !painelSala.options.length) {

                salas.forEach(function (sala) {

                    const opcao = document.createElement("option");
                    opcao.value = sala.nome;
                    opcao.textContent = sala.nome + " · " + sala.especialidade;
                    painelSala.appendChild(opcao);

                });

                try {

                    const salva = localStorage.getItem("painelSala");
                    if (salva && salas.some(function (s) { return s.nome === salva; })) painelSala.value = salva;

                } catch (erro) {

                    // Sem localStorage: fica a primeira sala

                }

            }

            const escolhida = salas.find(function (s) { return painelSala && s.nome === painelSala.value; });

            proximo = escolhida ? escolhida.proximo : await api("/fila-atendimento/proximo");

        }

        // O tipo mudou enquanto a resposta chegava: a próxima consulta corrige
        if (tipo !== tipoChamada) {

            return;

        }

        if (proximo) {

            painelProximoTexto.textContent =
                proximo.codigo + " · " + proximo.nome +
                (tipo === "consulta" && proximo.prioridade ? " (" + proximo.prioridade + ")" : "");

            if (painelTextoChamar) {

                painelTextoChamar.textContent = "Chamar " + proximo.codigo;

            }

            painelBtnChamar.title =
                "Chama " + proximo.codigo + " (" + proximo.nome + ") e mostra na TV";

        } else {

            painelProximoTexto.textContent =
                tipo === "triagem"
                    ? "Ninguém aguardando triagem"
                    : "Ninguém aguardando para esta sala";

            if (painelTextoChamar) {

                painelTextoChamar.textContent = "Chamar próximo";

            }

            painelBtnChamar.title = "";

        }

        painelProximo.classList.toggle("vazio", !proximo);

    }

    async function carregarPainel() {

        const respostas = await Promise.all([api("/painel"), carregarProximo()]);

        const painel = respostas[0];

        if (painelBtnRechamar) {

            // Rechamar só faz sentido depois que alguém foi chamado
            painelBtnRechamar.disabled = !painel.ultima;

            painelBtnRechamar.title = painel.ultima
                ? "Chama de novo " + painel.ultima.codigo + " (" + painel.ultima.nome + ")"
                : "Ninguém foi chamado ainda";

        }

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

            painelDestino.textContent = chamada.destino || "Sala";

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


// DADOS DE EXEMPLO (demonstração)
// Os dados ficam só na memória do servidor: este botão recria pacientes de teste
// em 1 clique, usando as mesmas rotas da recepção e da triagem.

// Cada cenário mostra uma regra das filas. pref = preferencial; emerg = entra direto como Vermelho;
// sem cor = fica aguardando triagem; sv = sinais vitais coerentes com a cor.
const CENARIOS_EXEMPLO = {
    completo: {
        titulo: "Dia movimentado (todas as salas)",
        dica: "Uma fila por sala no dashboard. A Emergência já chamou o Vermelho. No painel, chame cada sala: cada uma chama o próximo da sua especialidade. 3 pacientes ainda aguardam triagem.",
        chamarSala: "Emergência",
        pacientes: [
            { nome: "Ana Souza", idade: 34, queixa: "Dor no peito e falta de ar", cor: "Laranja", esp: "Cardiologia", sv: { saturacao: 88, frequenciaCardiaca: 135 } },
            { nome: "Bruno Lima", idade: 8, queixa: "Febre alta há dois dias", cor: "Amarelo", esp: "Pediatria", sv: { temperatura: 39.4 } },
            { nome: "Carla Mendes", idade: 52, queixa: "Convulsão em casa", cor: "Vermelho", esp: "Clínico Geral" },
            { nome: "Diego Rocha", idade: 27, queixa: "Fratura no braço após queda", cor: "Amarelo", esp: "Ortopedia", sv: { dor: 7 } },
            { nome: "Elisa Martins", idade: 41, queixa: "Dor de dente", cor: "Verde", esp: "Odontologia", sv: { dor: 4 } },
            { nome: "Fábio Alves", idade: 80, queixa: "Tosse persistente", cor: "Amarelo", esp: "Clínico Geral", pref: true, sv: { temperatura: 38.2 } },
            { nome: "Gabriela Nunes", idade: 23, queixa: "Renovação de receita", cor: "Azul", esp: "Clínico Geral" },
            { nome: "Helena Prado", idade: 29, queixa: "Sangramento na gestação", cor: "Laranja", esp: "Ginecologia", pref: true, sv: { pressaoSistolica: 85 } },
            { nome: "Igor Santos", idade: 5, queixa: "Dor de ouvido", cor: "Verde", esp: "Pediatria" },
            { nome: "Henrique Dias", idade: 60, queixa: "Dor de cabeça forte", pref: true },
            { nome: "Isabela Costa", idade: 30, queixa: "Dor de garganta" },
            { nome: "João Pereira", idade: 45, queixa: "Corte na mão" }
        ]
    },
    preferencial: {
        titulo: "Triagem: preferencial x comum",
        dica: "7 pacientes aguardando triagem. Na triagem, chame um por vez: entram 2 preferenciais e 1 comum, e assim por diante. Quando um dos lados acaba, chama o outro.",
        pacientes: [
            { nome: "Marcos Silva", idade: 35, queixa: "Dor nas costas" },
            { nome: "Neide Ramos", idade: 72, queixa: "Tontura", pref: true },
            { nome: "Otávio Reis", idade: 40, queixa: "Dor de estômago" },
            { nome: "Paula Gomes", idade: 31, queixa: "Enjoo na gestação", pref: true },
            { nome: "Quitéria Melo", idade: 68, queixa: "Pressão alta", pref: true },
            { nome: "Rafael Cruz", idade: 22, queixa: "Torção no tornozelo" },
            { nome: "Sílvio Moura", idade: 81, queixa: "Falta de ar leve", pref: true }
        ]
    },
    cores: {
        titulo: "Mesma sala: a cor manda",
        dica: "5 pacientes na Sala 01 (Clínico Geral), cadastrados do menos grave para o mais grave. Chame a Sala 01: sai o Laranja, depois o Amarelo, os Verdes na ordem de chegada e o Azul por último.",
        pacientes: [
            { nome: "Tânia Lopes", idade: 33, queixa: "Atestado médico", cor: "Azul", esp: "Clínico Geral" },
            { nome: "Ulisses Faria", idade: 44, queixa: "Gripe", cor: "Verde", esp: "Clínico Geral", sv: { temperatura: 37.8 } },
            { nome: "Vera Campos", idade: 65, queixa: "Vômitos desde ontem", cor: "Amarelo", esp: "Clínico Geral", pref: true, sv: { dor: 5 } },
            { nome: "Wagner Teles", idade: 38, queixa: "Dor abdominal", cor: "Verde", esp: "Clínico Geral", sv: { dor: 3 } },
            { nome: "Xênia Duarte", idade: 50, queixa: "Falta de ar", cor: "Laranja", esp: "Clínico Geral", sv: { saturacao: 87 } }
        ]
    },
    emergencia: {
        titulo: "Emergência: Vermelho e Laranja",
        dica: "A Emergência chama Vermelho e Laranja de qualquer especialidade. Chame a Emergência 3 vezes: sai o Vermelho (entrada direta na recepção) e depois os 2 Laranjas. Depois a Sala 02 chama o Verde e a Sala 05 o Amarelo.",
        pacientes: [
            { nome: "Yara Batista", idade: 6, queixa: "Dor de garganta", cor: "Verde", esp: "Pediatria" },
            { nome: "Zeca Antunes", idade: 58, queixa: "Palpitação", cor: "Amarelo", esp: "Cardiologia", sv: { frequenciaCardiaca: 115 } },
            { nome: "Alice Freitas", idade: 4, queixa: "Falta de ar e chiado", cor: "Laranja", esp: "Pediatria", sv: { saturacao: 86 } },
            { nome: "Breno Castro", idade: 63, queixa: "Dor no peito forte", cor: "Laranja", esp: "Cardiologia", pref: true, sv: { dor: 9, pressaoSistolica: 185 } },
            { nome: "Caio Moreira", idade: 47, queixa: "Atropelamento, inconsciente", emerg: true }
        ]
    },
    semSala: {
        titulo: "Especialidade sem sala própria",
        dica: "\"Outro\" não tem sala própria e entra na fila da Sala 01 (Clínico Geral), junto com os de Clínico Geral, pela cor e pela chegada.",
        pacientes: [
            { nome: "Daniela Pires", idade: 36, queixa: "Mancha na pele", cor: "Verde", esp: "Outro" },
            { nome: "Eduardo Viana", idade: 49, queixa: "Dor de cabeça", cor: "Verde", esp: "Clínico Geral" },
            { nome: "Flávia Rezende", idade: 27, queixa: "Crise alérgica", cor: "Amarelo", esp: "Outro", sv: { dor: 5 } },
            { nome: "Gustavo Leal", idade: 55, queixa: "Retorno de exames", cor: "Azul", esp: "Clínico Geral" }
        ]
    }
};

async function carregarExemplos(botao) {

    const seletor = document.getElementById("cenarioExemplos");
    const cenario = CENARIOS_EXEMPLO[seletor ? seletor.value : "completo"] || CENARIOS_EXEMPLO.completo;

    if (!confirm("Criar o cenário \"" + cenario.titulo + "\" (" + cenario.pacientes.length + " pacientes de teste)?")) {

        return;

    }

    let criou = false;

    await comBotao(botao, async function () {

        try {

            for (const ex of cenario.pacientes) {

                const paciente = await api("/pacientes", {
                    metodo: "POST",
                    corpo: {
                        nome: ex.nome + " (exemplo)",
                        idade: ex.idade,
                        telefone: "(31) 90000-0000",
                        endereco: "Endereço de teste",
                        queixa: ex.queixa,
                        preferencial: !!ex.pref,
                        emergencia: !!ex.emerg
                    }
                });

                if (ex.cor) {

                    await api("/pacientes/" + encodeURIComponent(paciente.codigo) + "/classificacao", {
                        metodo: "POST",
                        corpo: Object.assign({ prioridade: ex.cor, especialidade: ex.esp, observacao: "" }, ex.sv || {})
                    });

                }

            }

            if (cenario.chamarSala) {

                await api("/fila-atendimento/chamar", { metodo: "POST", corpo: { sala: cenario.chamarSala } });

            }

            criou = true;

        } catch (erro) {

            alert(mensagemErro("criar os exemplos", erro));

        }

        await carregarDashboard();

    });

    if (criou) {

        alert(cenario.titulo + "\n\n" + cenario.dica);

    }

}

document.addEventListener("DOMContentLoaded", function () {

    const botao = document.getElementById("btnExemplos");

    if (botao) {

        botao.addEventListener("click", function () { carregarExemplos(botao); });

    }

});
