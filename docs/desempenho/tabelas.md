# Tabelas do benchmark

Gerado por `gerar_graficos.py` a partir de `benchmark.csv`. Mediana de 5 execuções.

## Inserção de todos (ms, cenário equilibrado)

| Pacientes | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) |
|---:|---:|---:|---:|
| 100 | 0,16 | 0,41 | 0,15 |
| 1.000 | 0,19 | 0,38 | 0,55 |
| 10.000 | 1,24 | 4,09 | 12,3 |
| 100.000 | 12,4 | 38,0 | 640 |
| 1.000.000 | 146 | 889 | não medido |

## Remoção de todos (ms, cenário equilibrado)

| Pacientes | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) |
|---:|---:|---:|---:|
| 100 | 0,28 | 0,08 | 0,02 |
| 1.000 | 1,19 | 0,22 | 0,08 |
| 10.000 | 7,69 | 1,84 | 0,54 |
| 100.000 | 116 | 15,5 | 10,1 |
| 1.000.000 | 1.684 | 249 | não medido |

## Ciclo completo (inserção + remoção) (ms, cenário equilibrado)

| Pacientes | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) |
|---:|---:|---:|---:|
| 100 | 0,44 | 0,49 | 0,17 |
| 1.000 | 1,38 | 0,59 | 0,63 |
| 10.000 | 8,93 | 5,93 | 12,9 |
| 100.000 | 128 | 53,5 | 650 |
| 1.000.000 | 1.830 | 1.139 | não medido |

## Pacientes processados por segundo (pacientes/s, cenário equilibrado)

| Pacientes | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) |
|---:|---:|---:|---:|
| 100 | 229.095 | 204.207 | 574.382 |
| 1.000 | 726.269 | 1.688.049 | 1.598.210 |
| 10.000 | 1.120.172 | 1.686.710 | 777.194 |
| 100.000 | 782.058 | 1.868.953 | 153.905 |
| 1.000.000 | 546.481 | 878.230 | não medido |

## Consulta do próximo (ns por consulta, cenário equilibrado)

| Pacientes | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) |
|---:|---:|---:|---:|
| 100 | 142 | 736 | 216 |
| 1.000 | 40,1 | 67,9 | 47,5 |
| 10.000 | 28,9 | 60,3 | 38,1 |
| 100.000 | 56,8 | 58,3 | 34,8 |
| 1.000.000 | 29,9 | 78,1 | não medido |

## Alteração de prioridade (µs por alteração, cenário equilibrado)

| Pacientes | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) |
|---:|---:|---:|---:|
| 100 | 3,47 | 8,23 | 2,64 |
| 1.000 | 1,39 | 1,26 | 1,67 |
| 10.000 | 5,93 | 1,85 | 4,48 |
| 100.000 | 47,1 | 2,92 | 26,2 |
| 1.000.000 | 406 | 6,65 | não medido |

## Busca por código percorrendo a fila (µs por busca, cenário equilibrado)

| Pacientes | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) |
|---:|---:|---:|---:|
| 100 | 0,34 | 12,5 | 0,40 |
| 1.000 | 2,04 | 13,7 | 1,92 |
| 10.000 | 36,6 | 312 | 33,5 |
| 100.000 | 682 | 4.095 | 654 |
| 1.000.000 | 8.204 | 63.352 | não medido |

## Busca por código no HashMap (ns por busca, cenário equilibrado)

| Pacientes | HashMap |
|---:|---:|
| 100 | 266 |
| 1.000 | 184 |
| 10.000 | 128 |
| 100.000 | 174 |
| 1.000.000 | 256 |

## Ciclo completo por cenário com 100.000 pacientes (ms)

| Cenário | Heap (PriorityQueue) | Árvore (TreeSet) | Lista ordenada (ArrayList) | Mais rápida |
|---|---:|---:|---:|---|
| Equilibrado | 128 | 53,5 | 650 | Árvore (TreeSet) |
| Maioria azul | 140 | 80,6 | 988 | Árvore (TreeSet) |
| Maioria vermelho | 92,8 | 58,4 | 958 | Árvore (TreeSet) |
| Mesma prioridade | 96,1 | 57,9 | 1.379 | Árvore (TreeSet) |
| Chegada aleatória | 149 | 145 | 762 | Árvore (TreeSet) |

## Ciclo completo por cenário com 1.000.000 pacientes (ms)

| Cenário | Heap (PriorityQueue) | Árvore (TreeSet) | Mais rápida |
|---|---:|---:|---|
| Equilibrado | 1.830 | 1.139 | Árvore (TreeSet) |
| Maioria azul | 1.777 | 884 | Árvore (TreeSet) |
| Maioria vermelho | 1.727 | 1.046 | Árvore (TreeSet) |
| Mesma prioridade | 1.323 | 942 | Árvore (TreeSet) |
| Chegada aleatória | 3.416 | 2.060 | Árvore (TreeSet) |
