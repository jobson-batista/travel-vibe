# Requisitos — travel-vibe-app

Levantados em 2026-12-19.

## Problema
O usuário viaja de carro várias vezes por mês e quer registrar os lugares que visita (restaurantes, museus etc.), com local exato e uma avaliação, para consultar quando voltar à cidade. Também quer ver os lugares que os amigos visitaram e o que acharam.

## Plataforma
- Aplicação web, pensada primeiro para o celular.

## Requisitos funcionais
| ID | Requisito |
|---|---|
| RF01 | Cadastro e login por **e-mail e senha** (outros métodos ficam para depois). |
| RF02 | Registrar um lugar: nome, tipo (restaurante, museu…), local, data da visita. |
| RF03 | Marcar o local de **duas formas**: GPS do celular no momento, ou busca por nome/endereço. |
| RF04 | Avaliar o lugar com **nota de 1 a 5** e **comentário**. |
| RF05 | Anexar **fotos** ao registro. |
| RF06 | Ver o próprio histórico em **mapa** (pinos) ou em **lista**; o usuário alterna entre os dois. |
| RF07 | Filtrar a lista (ao menos por cidade e nota). |
| RF08 | **Amizade mútua**: um usuário envia o pedido; quando o outro aceita, os dois passam a ver os registros um do outro. |
| RF09 | Por padrão, os registros só são visíveis para **amigos aprovados**. |
| RF10 | Os registros dos amigos aparecem numa **tela separada** (feed de atividades), sem se misturar aos seus. |
| RF11 | **Funcionamento offline**: dá para registrar (incluindo fotos) sem internet; quando a conexão volta, o app envia os registros ao servidor e se atualiza. |

## Pontos em aberto
- Tecnologias (frontend, backend, banco, armazenamento das fotos) e onde hospedar.
- Provedor de mapa e de busca de endereços (Google Maps, OpenStreetMap…), que influi no custo.
- Limite de fotos por registro e de tamanho de cada foto.
- Se dá para editar ou excluir um registro e desfazer uma amizade.
- O que fazer quando o mesmo registro for editado em dois aparelhos enquanto estiverem offline.
