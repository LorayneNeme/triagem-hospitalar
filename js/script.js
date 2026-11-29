// LEITURA SEGURA DO LOCALSTORAGE
// Se o valor estiver corrompido, devolve uma lista vazia em vez de quebrar a página.

function lerLista(chave) {

    try {

        const valor =
            JSON.parse(
                localStorage.getItem(chave)
            );

        if (!Array.isArray(valor)) {

            return [];

        }

        return valor.filter(
            function (item) {

                return item !== null &&
                    typeof item === "object";

            }
        );

    } catch (erro) {

        console.warn(
            "Dado inválido no localStorage (" + chave + "). Usando lista vazia."
        );

        return [];

    }

}


// LEITURA DOS PACIENTES
// Corrige grafias antigas do status (maiúsculas, espaços) e status ausente.

function statusCanonico(paciente) {

    const validos = [
        "Aguardando triagem",
        "Aguardando atendimento",
        "Em atendimento"
    ];

    const texto =
        String(paciente.status || "")
            .trim()
            .replace(/\s+/g, " ")
            .toLowerCase();

    for (let i = 0; i < validos.length; i++) {

        if (validos[i].toLowerCase() === texto) {

            return validos[i];

        }

    }

    if (!texto) {

        return paciente.prioridade
            ? "Aguardando atendimento"
            : "Aguardando triagem";

    }

    return paciente.status;

}

function lerPacientes() {

    return lerLista("pacientes").map(
        function (paciente) {

            paciente.status =
                statusCanonico(paciente);

            return paciente;

        }
    );

}


// ÚLTIMA CHAMADA DO PAINEL
// Fica no localStorage para o painel sobreviver a recarregar
// e para outras abas verem a chamada na hora.

function lerUltimaChamada() {

    try {

        const valor =
            JSON.parse(
                localStorage.getItem("ultimaChamada")
            );

        if (
            valor &&
            typeof valor === "object" &&
            valor.codigo
        ) {

            return valor;

        }

    } catch (erro) {

        console.warn(
            "Dado inválido no localStorage (ultimaChamada)."
        );

    }

    return null;

}

function salvarUltimaChamada(paciente, tipo) {

    localStorage.setItem(
        "ultimaChamada",
        JSON.stringify({
            codigo: paciente.codigo,
            nome: paciente.nome || "",
            tipo: tipo,
            sala: paciente.sala || "",
            especialidade: paciente.especialidade || "",
            horario: new Date().toISOString()
        })
    );

}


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


// CÓDIGO ÚNICO DO PACIENTE
// Contador sequencial no localStorage, pulando códigos que já existem.

function gerarCodigoPaciente(pacientes) {

    let contador =
        parseInt(
            localStorage.getItem("contadorCodigo"),
            10
        ) || 0;

    let codigo;

    do {

        contador++;

        codigo =
            "A" + String(contador).padStart(3, "0");

    } while (
        pacientes.some(
            function (p) {

                return p.codigo === codigo;

            }
        )
    );

    localStorage.setItem(
        "contadorCodigo",
        String(contador)
    );

    return {
        codigo: codigo,
        ordem: contador
    };

}


// Verifica a virada do dia antes de desenhar qualquer lista

verificarNovoDia();


// CADASTRO DE PACIENTE

const formulario = document.getElementById("formCadastro");

if (formulario) {

    formulario.addEventListener("submit", function (event) {

        event.preventDefault();

        const nome = document.getElementById("nome").value.trim();
        const idadeTexto = document.getElementById("idade").value.trim();
        const telefone = document.getElementById("telefone").value;
        const endereco = document.getElementById("endereco").value;
        const queixa = document.getElementById("queixa").value.trim();

        // Valida os dados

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

        const digitosTelefone =
            telefone.replace(/\D/g, "");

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

        // Recupera pacientes já cadastrados

        const pacientesSalvos =
            lerPacientes();

        // Gera o código do paciente

        const novoCodigo =
            gerarCodigoPaciente(pacientesSalvos);

        const codigo =
            novoCodigo.codigo;

        // Cria o paciente

        const paciente = {

            codigo: codigo,

            ordemChegada: novoCodigo.ordem,

            nome: nome,

            idade: idade,

            telefone: telefone,

            endereco: endereco,

            queixa: queixa,

            horarioChegada:
                new Date().toISOString(),

            status:
                "Aguardando triagem"

        };

        // Adiciona o paciente

        pacientesSalvos.push(paciente);

        // Salva no navegador

        localStorage.setItem(
            "pacientes",
            JSON.stringify(pacientesSalvos)
        );

        // Mostra confirmação

        const confirmacao =
            document.getElementById(
                "confirmacaoCadastro"
            );

        const codigoPaciente =
            document.getElementById(
                "codigoPaciente"
            );

        const tituloCadastro =
            document.getElementById(
                "tituloCadastro"
            );

        if (confirmacao && codigoPaciente) {

            codigoPaciente.textContent =
                codigo;

            confirmacao.style.display =
                "block";

            formulario.style.display =
                "none";

            if (tituloCadastro) {

                tituloCadastro.style.display =
                    "none";

            }

        }

    });

}


// IMPRIMIR CÓDIGO

const btnImprimirCodigo =
    document.getElementById(
        "btnImprimirCodigo"
    );

if (btnImprimirCodigo) {

    btnImprimirCodigo.addEventListener(
        "click",
        function () {

            const codigo =
                document.getElementById(
                    "codigoPaciente"
                ).textContent;

            const janela =
                window.open(
                    "",
                    "_blank",
                    "width=500,height=500"
                );

            janela.document.write(`

                <!DOCTYPE html>

                <html lang="pt-BR">

                <head>

                    <meta charset="UTF-8">

                    <title>
                        Código do Paciente
                    </title>

                    <style>

                        body {
                            font-family: Arial, sans-serif;
                            text-align: center;
                            padding: 50px;
                        }

                        h2 {
                            margin-bottom: 30px;
                        }

                        .codigo {
                            font-size: 60px;
                            font-weight: bold;
                            margin: 30px 0;
                        }

                        p {
                            font-size: 18px;
                        }

                    </style>

                </head>

                <body>

                    <h2>
                        Triagem Hospitalar
                    </h2>

                    <p>
                        Código do paciente
                    </p>

                    <div class="codigo">
                        ${codigo}
                    </div>

                    <p>
                        Aguarde sua chamada.
                    </p>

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
    document.getElementById(
        "btnNovoCadastro"
    );

if (btnNovoCadastro) {

    btnNovoCadastro.addEventListener(
        "click",
        function () {

            if (formulario) {

                formulario.reset();

                formulario.style.display =
                    "block";

            }

            const confirmacao =
                document.getElementById(
                    "confirmacaoCadastro"
                );

            if (confirmacao) {

                confirmacao.style.display =
                    "none";

            }

            const tituloCadastro =
                document.getElementById(
                    "tituloCadastro"
                );

            if (tituloCadastro) {

                tituloCadastro.style.display =
                    "flex";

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

            let valor =
                campoTelefone.value.replace(
                    /\D/g,
                    ""
                );

            if (valor.length > 11) {

                valor =
                    valor.substring(0, 11);

            }

            if (valor.length === 11) {

                // Celular: (11) 98765-4321

                valor =
                    valor.replace(
                        /^(\d{2})(\d{5})(\d{4})$/,
                        "($1) $2-$3"
                    );

            } else if (valor.length > 6) {

                // Fixo: (11) 2345-6789

                valor =
                    valor.replace(
                        /^(\d{2})(\d{4})(\d{0,4})$/,
                        "($1) $2-$3"
                    );

            } else if (valor.length > 2) {

                valor =
                    valor.replace(
                        /^(\d{2})(\d{0,5})$/,
                        "($1) $2"
                    );

            }

            campoTelefone.value =
                valor;

        }
    );

}


// DATA ATUAL

function atualizarDatas() {

    const hoje =
        new Date();

    const dia =
        String(
            hoje.getDate()
        ).padStart(2, "0");

    const meses = [

        "janeiro",
        "fevereiro",
        "março",
        "abril",
        "maio",
        "junho",
        "julho",
        "agosto",
        "setembro",
        "outubro",
        "novembro",
        "dezembro"

    ];

    const mes =
        meses[hoje.getMonth()];

    const ano =
        hoje.getFullYear();

    const data =
        `${dia} de ${mes} de ${ano}`;

    const dataAtual =
        document.getElementById(
            "dataAtual"
        );

    const dataPainel =
        document.getElementById(
            "dataPainel"
        );

    if (dataAtual) {

        dataAtual.textContent =
            data;

    }

    if (dataPainel) {

        dataPainel.textContent =
            data;

    }

}

atualizarDatas();


// CLASSIFICAÇÃO DE RISCO

const cardsRisco =
    document.querySelectorAll(
        ".risk-card"
    );

const btnConfirmar =
    document.getElementById(
        "btnConfirmar"
    );

let prioridadeSelecionada = null;

if (cardsRisco.length > 0) {

    cardsRisco.forEach(
        function (card) {

            card.addEventListener(
                "click",
                function () {

                    // Remove seleção anterior

                    cardsRisco.forEach(
                        function (item) {

                            item.classList.remove(
                                "selected"
                            );

                            const icone =
                                item.querySelector(
                                    ".risk-radio i"
                                );

                            if (icone) {

                                icone.className =
                                    "bi bi-circle";

                            }

                        }
                    );

                    // Seleciona o card

                    card.classList.add(
                        "selected"
                    );

                    const iconeSelecionado =
                        card.querySelector(
                            ".risk-radio i"
                        );

                    if (iconeSelecionado) {

                        iconeSelecionado.className =
                            "bi bi-check-circle-fill";

                    }

                    prioridadeSelecionada =
                        card.dataset.priority;

                    if (btnConfirmar) {

                        btnConfirmar.disabled =
                            false;

                    }

                }
            );

        }
    );

}


// CONFIRMAR CLASSIFICAÇÃO

if (btnConfirmar) {

    btnConfirmar.addEventListener(
        "click",
        function () {

            if (!prioridadeSelecionada) {

                alert(
                    "Erro: selecione uma classificação de risco."
                );

                return;

            }

            // Especialidade

            const campoEspecialidade =
                document.getElementById(
                    "especialidade"
                );

            const especialidade =
                campoEspecialidade
                    ? campoEspecialidade.value
                    : "";

            // Sala

            const campoSala =
                document.getElementById(
                    "sala"
                );

            const sala =
                campoSala
                    ? campoSala.value
                    : "";

            // Observação

            const campoObservacao =
                document.getElementById(
                    "observacao"
                );

            const observacao =
                campoObservacao
                    ? campoObservacao.value
                    : "";

            if (!especialidade) {

                alert(
                    "Erro: selecione a especialidade."
                );

                return;

            }

            if (!sala) {

                alert(
                    "Erro: selecione a sala."
                );

                return;

            }

            // Recupera pacientes

            const pacientes =
                lerPacientes();

            // Recupera paciente selecionado

            const codigoPaciente =
                localStorage.getItem(
                    "pacienteEmTriagem"
                );

            const paciente =
                pacientes.find(
                    function (p) {

                        return p.codigo ===
                            codigoPaciente;

                    }
                );

            if (!paciente) {

                alert(
                    "Erro: nenhum paciente selecionado para triagem."
                );

                return;

            }

            // Só classifica quem ainda aguarda triagem

            if (
                paciente.status !==
                "Aguardando triagem"
            ) {

                alert(
                    "Erro: este paciente já foi classificado."
                );

                btnConfirmar.disabled =
                    true;

                return;

            }

            // Atualiza os dados

            paciente.prioridade =
                prioridadeSelecionada;

            paciente.especialidade =
                especialidade;

            paciente.sala =
                sala;

            paciente.observacao =
                observacao;

            paciente.status =
                "Aguardando atendimento";

            // O status mudou: a marca de chamado para triagem não vale mais

            delete paciente.chamadoTriagem;

            paciente.horarioTriagem =
                new Date().toISOString();

            // Salva

            localStorage.setItem(
                "pacientes",
                JSON.stringify(pacientes)
            );

            // Impede uma segunda confirmação na mesma tela

            btnConfirmar.disabled =
                true;

            alert(
                "Classificação realizada com sucesso!\n\n" +

                "Código: " +
                paciente.codigo +

                "\nPaciente: " +
                paciente.nome +

                "\nClassificação: " +
                paciente.prioridade +

                "\nEspecialidade: " +
                paciente.especialidade +

                "\nSala: " +
                (
                    paciente.sala ||
                    "Não informada"
                )
            );

        }
    );

}


// FILA DE TRIAGEM

const listaPacientes =
    document.getElementById(
        "listaPacientes"
    );

const quantidadePacientes =
    document.getElementById(
        "quantidadePacientes"
    );

const semPacientes =
    document.getElementById(
        "semPacientes"
    );

if (listaPacientes) {

    carregarFilaTriagem();

    // Atualiza o tempo de espera a cada minuto

    setInterval(
        carregarFilaTriagem,
        60000
    );

}


function carregarFilaTriagem() {

    const pacientes =
        lerPacientes();

    const pacientesAguardando =
        pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Aguardando triagem";

            }
        );

    pacientesAguardando.sort(
        compararChegada
    );

    if (quantidadePacientes) {

        quantidadePacientes.textContent =
            pacientesAguardando.length;

    }

    listaPacientes.innerHTML = "";

    if (
        pacientesAguardando.length === 0
    ) {

        if (semPacientes) {

            semPacientes.style.display =
                "flex";

        }

        return;

    }

    if (semPacientes) {

        semPacientes.style.display =
            "none";

    }

    pacientesAguardando.forEach(
        function (paciente) {

            const card =
                document.createElement(
                    "div"
                );

            card.className =
                "patient-card";

            card.innerHTML = `

                <div class="patient-code">

                    <span>Senha</span>

                    <strong>
                        ${escaparHTML(paciente.codigo)}
                    </strong>

                </div>

                <div class="patient-info">

                    <h3>
                        ${escaparHTML(paciente.nome)}
                    </h3>

                    <p>
                        <i class="bi bi-chat-left-text"></i>
                        ${escaparHTML(paciente.queixa)}
                    </p>

                </div>

                <div class="patient-time">

                    <span>
                        Chegada
                    </span>

                    <strong>
                        ${formatarHorario(
                            paciente.horarioChegada
                        )}
                    </strong>

                    <small class="tempo-espera">

                        ${calcularEspera(
                            paciente.horarioChegada
                        )}

                    </small>

                </div>

                <div class="patient-actions">

                    <button
                        type="button"
                        class="btn-iniciar"
                        data-codigo="${escaparHTML(paciente.codigo)}">

                        <i class="bi bi-play-fill"></i>

                        Iniciar triagem

                    </button>

                    <button
                        type="button"
                        class="btn-remover"
                        data-codigo="${escaparHTML(paciente.codigo)}"
                        title="Remover paciente">

                        <i class="bi bi-trash3"></i>

                    </button>

                </div>

            `;

            listaPacientes.appendChild(
                card
            );

        }
    );

    const botoes =
        document.querySelectorAll(
            ".btn-iniciar"
        );

    botoes.forEach(
        function (botao) {

            botao.addEventListener(
                "click",
                function () {

                    const codigo =
                        botao.getAttribute(
                            "data-codigo"
                        );

                    localStorage.setItem(
                        "pacienteEmTriagem",
                        codigo
                    );

                    // Registra a chamada para o painel da TV

                    const pacientesAtuais =
                        lerPacientes();

                    const pacienteIniciado =
                        pacientesAtuais.find(
                            function (p) {

                                return p.codigo === codigo;

                            }
                        );

                    if (pacienteIniciado) {

                        pacienteIniciado.chamadoTriagem =
                            new Date().toISOString();

                        localStorage.setItem(
                            "pacientes",
                            JSON.stringify(pacientesAtuais)
                        );

                        salvarUltimaChamada(
                            pacienteIniciado,
                            "triagem"
                        );

                    }

                    window.location.href =
                        "triagem.html";

                }
            );

        }
    );

    const botoesRemover =
        document.querySelectorAll(
            ".btn-remover"
        );

    botoesRemover.forEach(
        function (botao) {

            botao.addEventListener(
                "click",
                function () {

                    const codigo =
                        botao.getAttribute(
                            "data-codigo"
                        );

                    const pacientes =
                        lerPacientes();

                    const paciente =
                        pacientes.find(
                            function (p) {

                                return p.codigo ===
                                    codigo;

                            }
                        );

                    if (!paciente) {

                        return;

                    }

                    const confirmar =
                        confirm(
                            "Tem certeza que deseja remover o paciente " +
                            paciente.nome +
                            " da fila?"
                        );

                    if (!confirmar) {

                        return;

                    }

                    const novaLista =
                        pacientes.filter(
                            function (p) {

                                return p.codigo !==
                                    codigo;

                            }
                        );

                    localStorage.setItem(
                        "pacientes",
                        JSON.stringify(
                            novaLista
                        )
                    );

                    carregarFilaTriagem();

                }
            );

        }
    );

}


// FORMATAR HORÁRIO

function formatarHorario(data) {

    const dataObj =
        new Date(data);

    if (isNaN(dataObj.getTime())) {

        return "--:--";

    }

    const horas =
        String(
            dataObj.getHours()
        ).padStart(2, "0");

    const minutos =
        String(
            dataObj.getMinutes()
        ).padStart(2, "0");

    return `${horas}:${minutos}`;

}


// TEMPO DE ESPERA

function calcularEspera(data) {

    const chegada =
        new Date(data);

    if (isNaN(chegada.getTime())) {

        return "Sem horário de chegada";

    }

    const agora =
        new Date();

    const diferenca =
        agora - chegada;

    const minutos =
        Math.floor(
            diferenca / 60000
        );

    if (minutos < 1) {

        return "Agora";

    }

    if (minutos < 60) {

        return `${minutos} min aguardando`;

    }

    const horas =
        Math.floor(
            minutos / 60
        );

    const minutosRestantes =
        minutos % 60;

    if (minutosRestantes === 0) {

        return `${horas}h aguardando`;

    }

    return `${horas}h ${minutosRestantes}min aguardando`;

}


// DASHBOARD DA EQUIPE

const totalPacientes =
    document.getElementById("totalPacientes");

const aguardandoTriagem =
    document.getElementById("aguardandoTriagem");

const aguardandoAtendimento =
    document.getElementById("aguardandoAtendimento");

const emAtendimento =
    document.getElementById("emAtendimento");

const listaAtendimento =
    document.getElementById("listaAtendimento");

const semAtendimento =
    document.getElementById("semAtendimento");


// Variáveis dos gráficos

let graficoAtendimentos = null;
let graficoRisco = null;
let graficoQueixas = null;
let graficoIdade = null;


// Verifica a data atual

function obterDataHoje() {

    const hoje = new Date();

    const ano = hoje.getFullYear();

    const mes = String(
        hoje.getMonth() + 1
    ).padStart(2, "0");

    const dia = String(
        hoje.getDate()
    ).padStart(2, "0");

    return `${ano}-${mes}-${dia}`;
}


// Cria o resumo do dia

function criarResumoDoDia(pacientes, data) {

    const resumo = {

        data: data,

        // Conta só quem já foi atendido

        total: pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Em atendimento";

            }
        ).length,

        queixas: {},

        idades: {
            "0-12": 0,
            "13-17": 0,
            "18-29": 0,
            "30-59": 0,
            "60+": 0
        },

        riscos: {
            Vermelho: 0,
            Laranja: 0,
            Amarelo: 0,
            Verde: 0,
            Azul: 0
        }

    };


    pacientes.forEach(function (paciente) {

        // Conta as queixas

        const queixa =
            paciente.queixa || "Não informado";

        resumo.queixas[queixa] =
            (resumo.queixas[queixa] || 0) + 1;


        // Conta as idades

        const idade =
            Number(paciente.idade);

        if (
            paciente.idade === "" ||
            isNaN(idade) ||
            idade < 0
        ) {

            // Idade inválida não entra no gráfico

        } else if (idade <= 12) {

            resumo.idades["0-12"]++;

        } else if (idade <= 17) {

            resumo.idades["13-17"]++;

        } else if (idade <= 29) {

            resumo.idades["18-29"]++;

        } else if (idade <= 59) {

            resumo.idades["30-59"]++;

        } else if (idade >= 60) {

            resumo.idades["60+"]++;

        }


        // Conta as classificações

        if (
            paciente.prioridade &&
            resumo.riscos[paciente.prioridade] !== undefined
        ) {

            resumo.riscos[paciente.prioridade]++;

        }

    });

    return resumo;
}


// Guarda o dia anterior no histórico

function verificarNovoDia() {

    const hoje =
        obterDataHoje();

    const ultimaData =
        localStorage.getItem(
            "ultimaDataSistema"
        );


    // Primeiro acesso ao sistema

    if (!ultimaData) {

        localStorage.setItem(
            "ultimaDataSistema",
            hoje
        );

        return;
    }


    // Continua no mesmo dia

    if (ultimaData === hoje) {
        return;
    }


    // Recupera os pacientes do dia anterior

    const pacientes =
        lerPacientes();


    // Só os já atendidos vão para o histórico.
    // Quem ainda aguarda triagem ou atendimento continua na fila.

    const atendidos =
        pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Em atendimento";

            }
        );

    const aguardando =
        pacientes.filter(
            function (paciente) {

                return paciente.status !==
                    "Em atendimento";

            }
        );


    // Cria o histórico

    if (atendidos.length > 0) {

        const historico =
            lerLista("historicoAtendimentos");


        const resumo =
            criarResumoDoDia(
                atendidos,
                ultimaData
            );


        const indice =
            historico.findIndex(
                function (item) {

                    return item.data === ultimaData;

                }
            );


        if (indice >= 0) {

            historico[indice] =
                resumo;

        } else {

            historico.push(resumo);

        }


        localStorage.setItem(
            "historicoAtendimentos",
            JSON.stringify(historico)
        );

    }


    // No dia novo, quem ainda aguarda pode ser chamado de novo

    aguardando.forEach(
        function (paciente) {

            delete paciente.chamadoTriagem;

        }
    );


    // Tira da lista só os pacientes já atendidos

    localStorage.setItem(
        "pacientes",
        JSON.stringify(aguardando)
    );

    localStorage.removeItem(
        "ultimaChamada"
    );


    // Define o novo dia

    localStorage.setItem(
        "ultimaDataSistema",
        hoje
    );

}


// A verificação do dia roda no início do arquivo,
// antes de qualquer lista ser desenhada.


// Só executa se estiver no Dashboard

if (totalPacientes) {

    carregarDashboard();

}


// Carrega o Dashboard

function carregarDashboard() {

    const pacientes =
        lerPacientes();


    // CONTADORES

    // Atendimentos do dia: só quem já foi chamado para consulta

    totalPacientes.textContent =
        pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Em atendimento";

            }
        ).length;


    aguardandoTriagem.textContent =
        pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Aguardando triagem";

            }
        ).length;


    aguardandoAtendimento.textContent =
        pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Aguardando atendimento";

            }
        ).length;


    emAtendimento.textContent =
        pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Em atendimento";

            }
        ).length;


    // CLASSIFICAÇÕES

    const vermelho =
        contarRisco(
            pacientes,
            "Vermelho"
        );

    const laranja =
        contarRisco(
            pacientes,
            "Laranja"
        );

    const amarelo =
        contarRisco(
            pacientes,
            "Amarelo"
        );

    const verde =
        contarRisco(
            pacientes,
            "Verde"
        );

    const azul =
        contarRisco(
            pacientes,
            "Azul"
        );


    document.getElementById(
        "totalVermelho"
    ).textContent = vermelho;

    document.getElementById(
        "totalLaranja"
    ).textContent = laranja;

    document.getElementById(
        "totalAmarelo"
    ).textContent = amarelo;

    document.getElementById(
        "totalVerde"
    ).textContent = verde;

    document.getElementById(
        "totalAzul"
    ).textContent = azul;


    // PACIENTES AGUARDANDO ATENDIMENTO

    const pacientesAtendimento =
        pacientes.filter(
            function (paciente) {

                return paciente.status ===
                    "Aguardando atendimento";

            }
        );


    // Mesma ordem do painel: prioridade e, empatando, chegada

    pacientesAtendimento.sort(
        compararPrioridade
    );


    listaAtendimento.innerHTML = "";


    if (pacientesAtendimento.length === 0) {

        semAtendimento.style.display =
            "block";

    } else {

        semAtendimento.style.display =
            "none";


        pacientesAtendimento.forEach(
            function (paciente) {

                const card =
                    document.createElement("div");


                card.className =
                    "dashboard-patient";


                card.innerHTML = `

                    <div class="dashboard-patient-code">
                        ${escaparHTML(paciente.codigo)}
                    </div>

                    <div class="dashboard-patient-info">

                        <strong>
                            ${escaparHTML(paciente.nome)}
                        </strong>

                        <span>
                            Queixa: ${escaparHTML(paciente.queixa)}
                        </span>

                    </div>

                    <div class="dashboard-patient-priority">
                        ${escaparHTML(paciente.prioridade)}
                    </div>

                    <div class="dashboard-patient-specialty">
                        ${escaparHTML(paciente.especialidade || "Não informado")}
                    </div>

                    <div>

                        <span class="dashboard-status">
                            Aguardando atendimento
                        </span>

                    </div>

                `;


                listaAtendimento.appendChild(
                    card
                );

            }
        );

    }


    // Atualiza os gráficos

    atualizarGraficos(pacientes);

}


// Conta classificação de risco

function contarRisco(
    pacientes,
    risco
) {

    return pacientes.filter(
        function (paciente) {

            return paciente.prioridade ===
                risco;

        }
    ).length;

}


// Atualiza todos os gráficos

function atualizarGraficos(pacientes) {

    if (typeof Chart === "undefined") {

        // Se o CDN reserva ainda está carregando,
        // os gráficos são desenhados quando ele terminar.

        if (!window.chartReservaCarregando) {

            console.error(
                "Chart.js não foi carregado."
            );

        }

        return;
    }


    const historico =
        lerLista("historicoAtendimentos");


    const hoje =
        obterDataHoje();


    // Inclui o dia atual

    const resumoHoje =
        criarResumoDoDia(
            pacientes,
            hoje
        );


    const historicoCompleto =
        historico.filter(
            function (item) {

                return typeof item.data === "string" &&
                    item.data !== hoje;

            }
        );


    historicoCompleto.push(
        resumoHoje
    );


    // Ordena por data

    historicoCompleto.sort(
        function (a, b) {

            return a.data.localeCompare(
                b.data
            );

        }
    );


    // Gráfico de atendimentos

    criarGraficoAtendimentos(
        historicoCompleto
    );


    // Gráfico de risco

    criarGraficoRisco(
        resumoHoje
    );


    // Gráfico de queixas

    criarGraficoQueixas(
        resumoHoje
    );


    // Gráfico de idade

    criarGraficoIdade(
        resumoHoje
    );


    // Indicadores

    atualizarIndicadores(
        resumoHoje,
        historicoCompleto
    );

}


// GRÁFICO DE ATENDIMENTOS

function criarGraficoAtendimentos(
    historico
) {

    const canvas =
        document.getElementById(
            "graficoAtendimentos"
        );


    if (!canvas) return;


    const labels =
        historico.map(
            function (item) {

                const partes =
                    item.data.split("-");

                return partes[2] +
                    "/" +
                    partes[1];

            }
        );


    const valores =
        historico.map(
            function (item) {

                return item.total;

            }
        );


    if (graficoAtendimentos) {

        graficoAtendimentos.destroy();

    }


    graficoAtendimentos =
        new Chart(
            canvas,
            {

                type: "bar",

                data: {

                    labels: labels,

                    datasets: [
                        {

                            label:
                                "Atendimentos",

                            data:
                                valores,

                            borderWidth: 1

                        }
                    ]

                },

                options: {

                    responsive: true,

                    maintainAspectRatio: false,

                    scales: {

                        y: {

                            beginAtZero: true,

                            ticks: {

                                precision: 0

                            }

                        }

                    }

                }

            }
        );

}


// GRÁFICO DE RISCO

function criarGraficoRisco(
    resumo
) {

    const canvas =
        document.getElementById(
            "graficoRisco"
        );


    if (!canvas) return;


    if (graficoRisco) {

        graficoRisco.destroy();

    }


    graficoRisco =
        new Chart(
            canvas,
            {

                type: "doughnut",

                data: {

                    labels: [
                        "Vermelho",
                        "Laranja",
                        "Amarelo",
                        "Verde",
                        "Azul"
                    ],

                   datasets: [
    {

        data: [

            resumo.riscos.Vermelho,

            resumo.riscos.Laranja,

            resumo.riscos.Amarelo,

            resumo.riscos.Verde,

            resumo.riscos.Azul

        ],

        backgroundColor: [
            "#dc3545",
            "#fd7e14",
            "#ffc107",
            "#198754",
            "#0d6efd"
        ],

        borderWidth: 1

    }
]

                },

                options: {

                    responsive: true,

                    maintainAspectRatio: false

                }

            }
        );

}


// GRÁFICO DE QUEIXAS

function criarGraficoQueixas(
    resumo
) {

    const canvas =
        document.getElementById(
            "graficoQueixas"
        );


    if (!canvas) return;


    if (graficoQueixas) {

        graficoQueixas.destroy();

    }


    const lista =
        Object.entries(
            resumo.queixas
        )
        .sort(
            function (a, b) {

                return b[1] - a[1];

            }
        )
        .slice(0, 5);


    graficoQueixas =
        new Chart(
            canvas,
            {

                type: "bar",

                data: {

                    labels:
                        lista.map(
                            function (item) {

                                return item[0];

                            }
                        ),

                    datasets: [
                        {

                            label:
                                "Quantidade",

                            data:
                                lista.map(
                                    function (item) {

                                        return item[1];

                                    }
                                ),

                            borderWidth: 1

                        }
                    ]

                },

                options: {

                    indexAxis: "y",

                    responsive: true,

                    maintainAspectRatio: false

                }

            }
        );

}


// GRÁFICO DE IDADE

function criarGraficoIdade(
    resumo
) {

    const canvas =
        document.getElementById(
            "graficoIdade"
        );


    if (!canvas) return;


    if (graficoIdade) {

        graficoIdade.destroy();

    }


    graficoIdade =
        new Chart(
            canvas,
            {

                type: "bar",

                data: {

                    labels: [
                        "0-12",
                        "13-17",
                        "18-29",
                        "30-59",
                        "60+"
                    ],

                    datasets: [
                        {

                            label:
                                "Pacientes",

                            data: [

                                resumo.idades["0-12"],

                                resumo.idades["13-17"],

                                resumo.idades["18-29"],

                                resumo.idades["30-59"],

                                resumo.idades["60+"]

                            ],

                            borderWidth: 1

                        }
                    ]

                },

                options: {

                    responsive: true,

                    maintainAspectRatio: false,

                    scales: {

                        y: {

                            beginAtZero: true,

                            ticks: {

                                precision: 0

                            }

                        }

                    }

                }

            }
        );

}


// INDICADORES

function atualizarIndicadores(
    resumo,
    historico
) {

    const idade =
        Object.entries(
            resumo.idades
        )
        .sort(
            function (a, b) {

                return b[1] - a[1];

            }
        )[0];


    const queixa =
        Object.entries(
            resumo.queixas
        )
        .sort(
            function (a, b) {

                return b[1] - a[1];

            }
        )[0];


    const risco =
        Object.entries(
            resumo.riscos
        )
        .sort(
            function (a, b) {

                return b[1] - a[1];

            }
        )[0];


    const idadeElemento =
        document.getElementById(
            "idadePredominante"
        );

    const queixaElemento =
        document.getElementById(
            "queixaPrincipal"
        );

    const riscoElemento =
        document.getElementById(
            "riscoPrincipal"
        );

    const historicoElemento =
        document.getElementById(
            "totalHistorico"
        );


    if (idadeElemento) {

        idadeElemento.textContent =
            idade && idade[1] > 0
                ? idade[0]
                : "-";

    }


    if (queixaElemento) {

        queixaElemento.textContent =
            queixa
                ? queixa[0]
                : "-";

    }


    if (riscoElemento) {

        riscoElemento.textContent =
            risco && risco[1] > 0
                ? risco[0]
                : "-";

    }


    if (historicoElemento) {

        const totalHistorico =
            historico.reduce(
                function (total, item) {

                    return total +
                        Number(item.total || 0);

                },
                0
            );

        historicoElemento.textContent =
            totalHistorico;

    }

}

// PAINEL DO PACIENTE

const painelBtnTriagem =
    document.getElementById(
        "btnTriagem"
    );

const painelBtnConsulta =
    document.getElementById(
        "btnConsulta"
    );

const painelBtnChamar =
    document.getElementById(
        "btnChamar"
    );

const painelBtnRechamar =
    document.getElementById(
        "btnRechamar"
    );

const painelSenha =
    document.getElementById(
        "senhaAtual"
    );

const painelNome =
    document.getElementById(
        "nomeAtual"
    );

const painelStatus =
    document.getElementById(
        "textoStatus"
    );

const painelDestino =
    document.getElementById(
        "destinoAtual"
    );

const painelTv =
    document.getElementById(
        "painelTv"
    );

const painelBtnTelaCheia =
    document.getElementById(
        "btnTelaCheia"
    );

if (
    painelBtnTriagem &&
    painelBtnConsulta &&
    painelBtnChamar
) {

    let tipoChamada =
        "triagem";

    let pacienteChamado =
        null;

    // Tipo da última chamada, usado pelo "Rechamar"

    let tipoUltimaChamada =
        "triagem";


    // TRIAGEM

    painelBtnTriagem.addEventListener(
        "click",
        function () {

            tipoChamada =
                "triagem";

            painelBtnTriagem.classList.add(
                "ativo"
            );

            painelBtnTriagem.classList.add(
                "active"
            );

            painelBtnConsulta.classList.remove(
                "ativo"
            );

            painelBtnConsulta.classList.remove(
                "active"
            );

            limparPainel();

        }
    );


    // CONSULTA

    painelBtnConsulta.addEventListener(
        "click",
        function () {

            tipoChamada =
                "consulta";

            painelBtnConsulta.classList.add(
                "ativo"
            );

            painelBtnConsulta.classList.add(
                "active"
            );

            painelBtnTriagem.classList.remove(
                "ativo"
            );

            painelBtnTriagem.classList.remove(
                "active"
            );

            limparPainel();

        }
    );


    // CHAMAR PRÓXIMO

    painelBtnChamar.addEventListener(
        "click",
        function () {

            const pacientes =
                lerPacientes();

            let pacientesDisponiveis =
                [];


            // FILA DA TRIAGEM
            // Pula quem já foi chamado para a triagem

            if (
                tipoChamada ===
                "triagem"
            ) {

                const aguardandoTriagem =
                    pacientes.filter(
                        function (paciente) {

                            return paciente.status ===
                                "Aguardando triagem";

                        }
                    );

                pacientesDisponiveis =
                    aguardandoTriagem.filter(
                        function (paciente) {

                            return !paciente.chamadoTriagem;

                        }
                    );

                pacientesDisponiveis.sort(
                    compararChegada
                );

                // Todos já foram chamados e ninguém foi triado:
                // chama de novo quem foi chamado há mais tempo

                if (pacientesDisponiveis.length === 0) {

                    pacientesDisponiveis =
                        aguardandoTriagem.sort(
                            function (a, b) {

                                const diferenca =
                                    (Date.parse(a.chamadoTriagem) || 0) -
                                    (Date.parse(b.chamadoTriagem) || 0);

                                return diferenca !== 0
                                    ? diferenca
                                    : compararChegada(a, b);

                            }
                        );

                }

            }


            // FILA DE CONSULTA

            else {

                pacientesDisponiveis =
                    pacientes.filter(
                        function (paciente) {

                            return paciente.status ===
                                "Aguardando atendimento";

                        }
                    );

                // Prioridade e, empatando, ordem de chegada

                pacientesDisponiveis.sort(
                    compararPrioridade
                );

            }


            // NENHUM PACIENTE

            if (
                pacientesDisponiveis.length ===
                0
            ) {

                alert(
                    tipoChamada === "triagem"

                        ? "Não há pacientes aguardando triagem."

                        : "Não há pacientes aguardando atendimento."
                );

                return;

            }


            // Pega o primeiro paciente

            pacienteChamado =
                pacientesDisponiveis[0];


            // Se for consulta, muda o status para Em atendimento.
            // Se for triagem, marca como chamado para não repetir.

            const indice =
                pacientes.indexOf(
                    pacienteChamado
                );

            if (indice !== -1) {

                if (
                    tipoChamada ===
                    "consulta"
                ) {

                    pacientes[indice].status =
                        "Em atendimento";

                } else {

                    pacientes[indice].chamadoTriagem =
                        new Date().toISOString();

                }

                localStorage.setItem(
                    "pacientes",
                    JSON.stringify(
                        pacientes
                    )
                );

            }


            tipoUltimaChamada =
                tipoChamada;

            // Guarda a chamada para recarregar e para outras abas

            salvarUltimaChamada(
                pacienteChamado,
                tipoUltimaChamada
            );

            mostrarPacientePainel(
                pacienteChamado,
                tipoUltimaChamada
            );

        }
    );


    // RECHAMAR

    if (painelBtnRechamar) {

        painelBtnRechamar.addEventListener(
            "click",
            function () {

                // Sem chamada nesta página, usa a última salva

                if (!pacienteChamado) {

                    restaurarUltimaChamada(true);

                }

                if (!pacienteChamado) {

                    alert(
                        "Nenhum paciente foi chamado ainda."
                    );

                    return;

                }

                // Usa o tipo da chamada original,
                // mesmo que o modo tenha mudado depois

                mostrarPacientePainel(
                    pacienteChamado,
                    tipoUltimaChamada
                );

            }
        );

    }


    // RESTAURA A ÚLTIMA CHAMADA SALVA

    function restaurarUltimaChamada(falar) {

        const ultima =
            lerUltimaChamada();

        if (!ultima) {

            return false;

        }

        pacienteChamado =
            ultima;

        tipoUltimaChamada =
            ultima.tipo === "consulta"
                ? "consulta"
                : "triagem";

        if (falar) {

            mostrarPacientePainel(
                pacienteChamado,
                tipoUltimaChamada
            );

        } else {

            mostrarPacientePainel(
                pacienteChamado,
                tipoUltimaChamada,
                true
            );

        }

        return true;

    }


    // Ao abrir o painel, mostra a última chamada (sem voz)

    restaurarUltimaChamada(false);


    // Chamadas feitas em outra aba aparecem na hora

    window.addEventListener(
        "storage",
        function (evento) {

            if (
                evento.key ===
                "ultimaChamada"
            ) {

                if (lerUltimaChamada()) {

                    restaurarUltimaChamada(true);

                } else {

                    pacienteChamado = null;

                    limparPainel();

                }

                return;

            }

            if (
                evento.key ===
                    "pacientes" &&
                pacienteChamado &&
                painelSenha &&
                painelSenha.textContent ===
                    pacienteChamado.codigo
            ) {

                // Atualiza nome, sala e especialidade do paciente na tela

                const atual =
                    lerPacientes().find(
                        function (p) {

                            return p.codigo ===
                                pacienteChamado.codigo;

                        }
                    );

                if (atual) {

                    pacienteChamado =
                        atual;

                    mostrarPacientePainel(
                        atual,
                        tipoUltimaChamada,
                        true
                    );

                }

            }

        }
    );


    // MOSTRA O PACIENTE

    // silencioso = true: só atualiza a tela, sem voz e sem animação

    function mostrarPacientePainel(
        paciente,
        tipo,
        silencioso
    ) {

        if (!paciente) {

            return;

        }

        painelSenha.textContent =
            paciente.codigo;

        painelNome.textContent =
            paciente.nome || "";


        if (
            tipo ===
            "triagem"
        ) {

            painelStatus.textContent =
                "PACIENTE CHAMADO PARA TRIAGEM";

            painelDestino.textContent =
                "TRIAGEM";

            if (!silencioso) {

                falarChamada(
                    paciente.codigo,
                    paciente.nome,
                    "triagem",
                    ""
                );

            }

        }


        else {

            painelStatus.textContent =
                "PACIENTE CHAMADO PARA CONSULTA";

            const sala =
                paciente.sala ||
                "Sala não informada";

            const especialidade =
                paciente.especialidade ||
                "Consulta";

            painelDestino.textContent =
                sala +
                " — " +
                especialidade;

            if (!silencioso) {

                falarChamada(
                    paciente.codigo,
                    paciente.nome,
                    "consulta",
                    sala
                );

            }

        }


        if (painelTv && !silencioso) {

            painelTv.classList.remove(
                "chamada-animada"
            );

            void painelTv.offsetWidth;

            painelTv.classList.add(
                "chamada-animada"
            );

        }

    }


    // LIMPA O PAINEL

    function limparPainel() {

        if (painelSenha) {

            painelSenha.textContent =
                "---";

        }

        if (painelNome) {

            painelNome.textContent =
                "Aguardando chamada";

        }

        if (
            tipoChamada ===
            "triagem"
        ) {

            painelStatus.textContent =
                "Próximo paciente para triagem";

            painelDestino.textContent =
                "Aguarde sua chamada";

        }

        else {

            painelStatus.textContent =
                "Próximo paciente para consulta";

            painelDestino.textContent =
                "Aguarde sua chamada";

        }

    }


    // CHAMADA POR VOZ

    function falarChamada(
        codigo,
        nome,
        tipo,
        sala
    ) {

        if (
            !("speechSynthesis" in window)
        ) {

            return;

        }

        window.speechSynthesis.cancel();

        let mensagem;


        if (tipo === "triagem") {

            mensagem =
                "Senha " +
                codigo +
                ". " +
                nome +
                ". Dirija-se à triagem.";

        }

        else {

            mensagem =
                "Senha " +
                codigo +
                ". " +
                nome +
                ". Dirija-se à " +
                (
                    sala ||
                    "consulta"
                ) +
                ".";

        }

        const fala =
            new SpeechSynthesisUtterance(
                mensagem
            );

        fala.lang =
            "pt-BR";

        fala.rate =
            0.9;

        fala.pitch =
            1;

        window.speechSynthesis.speak(
            fala
        );

    }


    // TELA CHEIA

    if (
        painelBtnTelaCheia &&
        painelTv
    ) {

        painelBtnTelaCheia.addEventListener(
            "click",
            async function (event) {

                event.preventDefault();

                event.stopPropagation();

                try {

                    if (
                        !document.fullscreenElement
                    ) {

                        await painelTv.requestFullscreen();

                    }

                    else {

                        await document.exitFullscreen();

                    }

                }

                catch (erro) {

                    console.error(
                        "Erro na tela cheia:",
                        erro
                    );

                }

            }
        );

    }


    // Atualiza ícone da tela cheia

    document.addEventListener(
        "fullscreenchange",
        function () {

            if (!painelBtnTelaCheia) {

                return;

            }

            if (
                document.fullscreenElement
            ) {

                painelBtnTelaCheia.innerHTML =
                    '<i class="bi bi-fullscreen-exit"></i>';

                painelBtnTelaCheia.title =
                    "Sair da tela cheia";

            }

            else {

                painelBtnTelaCheia.innerHTML =
                    '<i class="bi bi-arrows-fullscreen"></i>';

                painelBtnTelaCheia.title =
                    "Aumentar tela";

            }

        }
    );

}


// PESO DAS PRIORIDADES

function pesoPrioridade(
    prioridade
) {

    if (
        prioridade ===
        "Vermelho"
    ) {

        return 1;

    }

    if (
        prioridade ===
        "Laranja"
    ) {

        return 2;

    }

    if (
        prioridade ===
        "Amarelo"
    ) {

        return 3;

    }

    if (
        prioridade ===
        "Verde"
    ) {

        return 4;

    }

    if (
        prioridade ===
        "Azul"
    ) {

        return 5;

    }

    return 6;

}


// ORDEM DE CHEGADA
// Desempate pelo horário de chegada e, empatando, pela ordem de cadastro.
// Pacientes antigos sem ordemChegada ficam na ordem em que foram salvos
// (o sort do navegador é estável).

function tempoChegada(paciente) {

    const tempo =
        new Date(
            paciente.horarioChegada
        ).getTime();

    return isNaN(tempo)
        ? 0
        : tempo;

}

function compararChegada(a, b) {

    const diferenca =
        tempoChegada(a) -
        tempoChegada(b);

    if (diferenca !== 0) {

        return diferenca;

    }

    if (
        typeof a.ordemChegada === "number" &&
        typeof b.ordemChegada === "number"
    ) {

        return a.ordemChegada -
            b.ordemChegada;

    }

    return 0;

}

function compararPrioridade(a, b) {

    const diferenca =
        pesoPrioridade(a.prioridade) -
        pesoPrioridade(b.prioridade);

    if (diferenca !== 0) {

        return diferenca;

    }

    return compararChegada(a, b);

}