"""Gera os gráficos e as tabelas da análise de desempenho a partir de benchmark.csv.

Uso (na raiz do repositório):
    python docs/desempenho/gerar_graficos.py

Lê docs/desempenho/benchmark.csv (cópia de backend/resultados/benchmark.csv) e grava
os PNGs e tabelas.md na mesma pasta. Precisa de pandas e matplotlib.
"""
from pathlib import Path

import matplotlib

matplotlib.use("Agg")
import matplotlib.pyplot as plt  # noqa: E402
import pandas as pd  # noqa: E402

PASTA = Path(__file__).resolve().parent
CSV = PASTA / "benchmark.csv"

# Cor e marcador fixos por estrutura (a cor segue a estrutura em todos os gráficos).
ESTRUTURAS = {
    "Heap (PriorityQueue)": ("Heap (PriorityQueue)", "#2a78d6", "o"),
    "Árvore (TreeSet)": ("Árvore (TreeSet)", "#eb6834", "s"),
    "Lista ordenada (ArrayList)": ("Lista ordenada (ArrayList)", "#1baf7a", "^"),
}
CINZA_REF = "#6b6a63"
TEXTO = "#1f1f1d"
TEXTO_2 = "#5c5b55"
GRADE = "#e4e3de"

CENARIOS = {
    "EQUILIBRADO": "Equilibrado",
    "MAIORIA_AZUL": "Maioria azul",
    "MAIORIA_VERMELHO": "Maioria vermelho",
    "MESMA_PRIORIDADE": "Mesma prioridade",
    "CHEGADA_ALEATORIA": "Chegada aleatória",
}

plt.rcParams.update({
    "font.family": "DejaVu Sans",
    "font.size": 11,
    "axes.edgecolor": GRADE,
    "axes.labelcolor": TEXTO_2,
    "axes.titlecolor": TEXTO,
    "axes.titlesize": 13,
    "axes.titleweight": "bold",
    "axes.titlepad": 24,
    "xtick.color": TEXTO_2,
    "ytick.color": TEXTO_2,
    "axes.spines.top": False,
    "axes.spines.right": False,
    "legend.frameon": False,
})


def ler() -> pd.DataFrame:
    return pd.read_csv(CSV, sep=";", decimal=",", encoding="utf-8-sig")


def eixo_log(ax, ylabel):
    ax.set_xscale("log")
    ax.set_yscale("log")
    ax.set_xticks([100, 1_000, 10_000, 100_000, 1_000_000])
    ax.set_xticklabels(["100", "1 mil", "10 mil", "100 mil", "1 milhão"])
    ax.set_xlabel("Pacientes na fila (escala log)")
    ax.set_ylabel(ylabel)
    ax.grid(True, which="major", color=GRADE, linewidth=0.8)
    ax.minorticks_off()


def fmt(v: float) -> str:
    if v >= 100:
        s = f"{v:,.0f}"
    elif v >= 10:
        s = f"{v:,.1f}"
    else:
        s = f"{v:,.2f}"
    return s.replace(",", "X").replace(".", ",").replace("X", ".")


def linhas_por_estrutura(ax, df, coluna, rotular_fim=True):
    for chave, (nome, cor, marcador) in ESTRUTURAS.items():
        d = df[df.estrutura == chave].sort_values("n")
        if d.empty:
            continue
        ax.plot(d.n, d[coluna], color=cor, marker=marcador, markersize=7, linewidth=2,
                label=nome, markeredgecolor="white", markeredgewidth=1.2)
        if rotular_fim:
            ult = d.iloc[-1]
            ax.annotate(fmt(ult[coluna]), (ult.n, ult[coluna]), textcoords="offset points",
                        xytext=(8, 0), va="center", fontsize=10, color=TEXTO)


def salvar(fig, nome):
    fig.tight_layout()
    fig.savefig(PASTA / nome, dpi=200, facecolor="white")
    plt.close(fig)
    print("gravado", nome)


def grafico_ciclo(df):
    d = df[df.cenario == "EQUILIBRADO"]
    fig, ax = plt.subplots(figsize=(9, 5.2))
    linhas_por_estrutura(ax, d, "ciclo_ms")
    eixo_log(ax, "Tempo (ms, escala log)")
    ax.set_title("Ciclo completo: inserir e chamar todos os pacientes", loc="left")
    ax.text(0, 1.01, "Cenário equilibrado · mediana de 5 execuções · lista medida só até 100 mil (inserção O(n))",
            transform=ax.transAxes, fontsize=9.5, color=TEXTO_2)
    ax.legend(loc="upper left")
    ax.set_xlim(70, 2_500_000)
    salvar(fig, "1_ciclo_completo.png")


def grafico_insercao_remocao(df):
    d = df[df.cenario == "EQUILIBRADO"]
    fig, axes = plt.subplots(1, 2, figsize=(12, 5), sharey=True)
    for ax, coluna, titulo in [(axes[0], "insercao_ms", "Inserção de todos"),
                               (axes[1], "remocao_ms", "Remoção de todos (chamar o próximo)")]:
        linhas_por_estrutura(ax, d, coluna)
        eixo_log(ax, "Tempo (ms, escala log)")
        ax.set_title(titulo, loc="left")
        ax.set_xlim(70, 2_500_000)
    axes[1].set_ylabel("")
    axes[0].legend(loc="upper left")
    axes[0].text(0, 1.01, "Cenário equilibrado · mediana de 5 execuções · lista medida só até 100 mil",
                 transform=axes[0].transAxes, fontsize=9.5, color=TEXTO_2)
    fig.suptitle("Inserção e remoção: tempo para todos os pacientes", x=0.01, ha="left",
                 fontsize=14, fontweight="bold", color=TEXTO)
    salvar(fig, "2_insercao_e_remocao.png")


def grafico_alteracao(df):
    d = df[df.cenario == "EQUILIBRADO"]
    fig, ax = plt.subplots(figsize=(9, 5.2))
    linhas_por_estrutura(ax, d, "alteracao_us_por_op")
    eixo_log(ax, "Microssegundos por alteração (escala log)")
    ax.set_title("Alteração de prioridade: custo de uma alteração", loc="left")
    ax.text(0, 1.01, "Remover, mudar a cor e reinserir · cenário equilibrado · mediana de 5 · lista só até 100 mil",
            transform=ax.transAxes, fontsize=9.5, color=TEXTO_2)
    ax.legend(loc="upper left")
    ax.set_xlim(70, 2_500_000)
    salvar(fig, "3_alteracao_prioridade.png")


def grafico_busca(df):
    d = df[df.cenario == "EQUILIBRADO"]
    fig, ax = plt.subplots(figsize=(9, 5.2))
    d = d.assign(busca_fila_ns=d.busca_fila_us_por_op * 1000)
    linhas_por_estrutura(ax, d, "busca_fila_ns")
    mapa = d.groupby("n").busca_hashmap_ns.median().reset_index()
    ax.plot(mapa.n, mapa.busca_hashmap_ns, color=CINZA_REF, linestyle="--", marker="D", markersize=6,
            linewidth=2, label="HashMap por código (usado no sistema)", markeredgecolor="white")
    ult = mapa.iloc[-1]
    ax.annotate(fmt(ult.busca_hashmap_ns), (ult.n, ult.busca_hashmap_ns), textcoords="offset points",
                xytext=(8, 0), va="center", fontsize=10, color=TEXTO)
    eixo_log(ax, "Nanossegundos por busca (escala log)")
    ax.set_title("Busca de um paciente pelo código", loc="left")
    ax.text(0, 1.01, "Percorrer a fila (O(n)) contra o HashMap (O(1)) · equilibrado · mediana de 5 · lista só até 100 mil",
            transform=ax.transAxes, fontsize=9.5, color=TEXTO_2)
    ax.legend(loc="upper left")
    ax.set_xlim(70, 2_500_000)
    salvar(fig, "4_busca_por_codigo.png")


def grafico_cenarios(df, n=100_000):
    d = df[df.n == n]
    fig, ax = plt.subplots(figsize=(11, 5.2))
    largura = 0.26
    cen = list(CENARIOS)
    for i, (chave, (nome, cor, _)) in enumerate(ESTRUTURAS.items()):
        valores = [d[(d.estrutura == chave) & (d.cenario == c)].ciclo_ms.squeeze() for c in cen]
        xs = [j + (i - 1) * (largura + 0.02) for j in range(len(cen))]
        barras = ax.bar(xs, valores, width=largura, color=cor, label=nome, edgecolor="white", linewidth=2)
        for b, v in zip(barras, valores):
            ax.text(b.get_x() + b.get_width() / 2, v, fmt(v), ha="center", va="bottom", fontsize=8.5,
                    color=TEXTO)
    ax.set_xticks(range(len(cen)))
    ax.set_xticklabels([CENARIOS[c] for c in cen])
    ax.set_ylabel("Ciclo completo (ms)")
    ax.grid(True, axis="y", color=GRADE, linewidth=0.8)
    ax.set_axisbelow(True)
    ax.set_title(f"Ciclo completo nos cinco cenários, com {n:,} pacientes".replace(",", ".").replace("cenários.", "cenários,"), loc="left")
    ax.text(0, 1.01, "Inserir e chamar todos · mediana de 5 execuções · menor é melhor",
            transform=ax.transAxes, fontsize=9.5, color=TEXTO_2)
    ax.legend(loc="upper left", ncols=3)
    ax.set_ylim(0, ax.get_ylim()[1] * 1.22)
    salvar(fig, "5_cenarios_100mil.png")


def tabelas(df):
    linhas = ["# Tabelas do benchmark", "",
              "Gerado por `gerar_graficos.py` a partir de `benchmark.csv`. Mediana de 5 execuções.", ""]

    def tabela(titulo, coluna, unidade, cenario="EQUILIBRADO"):
        d = df[df.cenario == cenario]
        p = d.pivot(index="n", columns="estrutura", values=coluna)
        p = p[[c for c in ESTRUTURAS if c in p.columns]]
        linhas.append(f"## {titulo} ({unidade}, cenário {CENARIOS[cenario].lower()})")
        linhas.append("")
        linhas.append("| Pacientes | " + " | ".join(ESTRUTURAS[c][0] for c in p.columns) + " |")
        linhas.append("|---:|" + "---:|" * len(p.columns))
        for n, row in p.iterrows():
            celulas = ["não medido" if pd.isna(v) else fmt(v) for v in row]
            linhas.append(f"| {n:,} | ".replace(",", ".") + " | ".join(celulas) + " |")
        linhas.append("")

    tabela("Inserção de todos", "insercao_ms", "ms")
    tabela("Remoção de todos", "remocao_ms", "ms")
    tabela("Ciclo completo (inserção + remoção)", "ciclo_ms", "ms")
    tabela("Pacientes processados por segundo", "pacientes_por_segundo", "pacientes/s")
    tabela("Consulta do próximo", "consulta_ns", "ns por consulta")
    tabela("Alteração de prioridade", "alteracao_us_por_op", "µs por alteração")
    tabela("Busca por código percorrendo a fila", "busca_fila_us_por_op", "µs por busca")

    d = df[df.cenario == "EQUILIBRADO"].groupby("n").busca_hashmap_ns.median()
    linhas += ["## Busca por código no HashMap (ns por busca, cenário equilibrado)", "",
               "| Pacientes | HashMap |", "|---:|---:|"]
    linhas += [f"| {n:,} | ".replace(",", ".") + fmt(v) + " |" for n, v in d.items()]
    linhas.append("")

    for n in (100_000, 1_000_000):
        d = df[df.n == n]
        p = d.pivot(index="cenario", columns="estrutura", values="ciclo_ms").reindex(list(CENARIOS))
        p = p[[c for c in ESTRUTURAS if c in p.columns]]
        linhas.append(f"## Ciclo completo por cenário com {n:,} pacientes (ms)".replace(",", "."))
        linhas.append("")
        linhas.append("| Cenário | " + " | ".join(ESTRUTURAS[c][0] for c in p.columns) + " | Mais rápida |")
        linhas.append("|---|" + "---:|" * len(p.columns) + "---|")
        for c, row in p.iterrows():
            melhor = ESTRUTURAS[row.idxmin()][0]
            linhas.append(f"| {CENARIOS[c]} | " + " | ".join(fmt(v) for v in row) + f" | {melhor} |")
        linhas.append("")

    (PASTA / "tabelas.md").write_text("\n".join(linhas), encoding="utf-8")
    print("gravado tabelas.md")


if __name__ == "__main__":
    dados = ler()
    grafico_ciclo(dados)
    grafico_insercao_remocao(dados)
    grafico_alteracao(dados)
    grafico_busca(dados)
    grafico_cenarios(dados)
    tabelas(dados)
