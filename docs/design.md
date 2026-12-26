# Design — Travel Vibe

Atualizado em 2026-12-20. **Substitui a identidade de placas** (fundo de mapa, placas verde e marrom), a pedido do usuário. A referência é o BeReal. no Refero (telas do feed "My Friends"): https://refero.design/apps/search?app_id[id][]=174&query=My%20Friends%20feed%20photo%20location

**Assunto:** caderno de bordo de quem viaja de carro, dividido com um grupo pequeno de amigos. **Público:** o usuário e os amigos, no celular. **Função principal:** registrar um lugar em segundos e ver, em foto, onde os amigos estiveram.

## Conceito
Tela escura, em que a foto é a protagonista, como no BeReal.: fundo preto, texto branco, nenhum enfeite em volta da imagem. O app tem cara de rede de amigos íntima, não de guia turístico. Usamos o estilo, mas não a marca: nada do nome, da logo, da fonte ou da arte do BeReal. O nome "Travel Vibe" aparece centralizado no topo, em peso extra-negrito.

## Tokens
| Nome | Valor | Uso |
|---|---|---|
| Preto | `#000000` | Fundo de todas as telas |
| Superfície | `#1c1c1e` | Campos, caixas, quadro de foto ausente |
| Filete | `#2c2c2e` | Bordas de campos e separadores raros |
| Branco | `#ffffff` | Texto principal, botão principal (texto preto), estrelas |
| Cinza | `#8e8e93` | Texto secundário, aba inativa, ícone inativo |
| Vidro | `rgba(0,0,0,.55)` | Selos sobre a foto (local, contador) |
| Perigo | `#ff453a` | Excluir, erros |

Não há cor de destaque: a hierarquia vem do branco contra o cinza e do peso da fonte.

**Tema claro** (desde 20/12/2026, switch em Conta e no login; sem escolha, segue o aparelho): fundo `#ffffff`, texto `#000000`, superfície `#f2f2f7`, filete `#d1d1d6`, cinza `#6c6c70`, perigo `#d70015`. No CSS os nomes são de papel (`--bg`, `--fg`, `--surface`, `--muted`…), não de cor.

**Tipografia:** `system-ui` (SF Pro no iPhone, Roboto no Android) em todo o app. Nome do app com peso 800 e espaçamento negativo. Títulos com peso 700, texto com 400 e 500. Escala: 13 / 15 / 17 / 22 / 28 px. Sem caixa alta.

**Forma:** foto e caixas com cantos de 16 px; botões em pílula (999 px); avatar redondo com a inicial.

## Logo
Nome "travel vibe" em minúsculas, desenhado com traço grosso de pontas redondas, terminando num alfinete de mapa no lugar do ponto final. Branco sobre preto. Monograma "tv" para tamanhos pequenos. Arquivos, tamanhos e regras em `docs/logo/README.md`. No app: logo de 22 px no topo, 44 px no login e 16 px com 35% de opacidade no rodapé (fim da página, só com sessão aberta), com a versão da build embaixo (`hashcommit-DD-MM-AAAA`, 11 px, cinza).

## Layout
```
┌─────────────────────────────┐
│ [amigos]   Travel Vibe  (A) │ ← topo preto, nome centralizado
│     Lista       Mapa        │ ← abas de texto (ativa branca, inativa cinza)
│                             │
│ (A) Ana Prado               │
│     Tamandaré · 20 dez      │
│ ┌─────────────────────────┐ │
│ │                     1/3 │ │
│ │        foto 4:5         │ │
│ │    ( ⌖ Tamandaré )      │ │ ← selo de vidro
│ └─────────────────────────┘ │
│ Praia dos Carneiros         │
│ ★★★★★ Excelente  (☂ Praia)  │
│ Água morna e transparente…  │
└─────────────────────────────┘
[ Lugares ]  ( ◯ )  [ Amigos ][ Conta ]  ← barra preta, botão central branco; número vermelho em Amigos quando há novidades
```
- Coluna única, até 600 px, centralizada no desktop.
- **Feed de amigos:**
  - o cabeçalho do registro tem avatar, nome e "cidade · data da visita";
  - foto em 4:5 com cantos de 16 px; as outras (até 5) ficam numa faixa que rola para o lado, com contador "1/3";
  - o selo de local (vidro, centralizado embaixo) fica sobre a foto;
  - abaixo da foto: nome do lugar, nota com estrelas brancas, rótulo em palavras e chip do tipo, e o comentário do autor;
  - os registros são separados por espaço, sem filetes nem cartões.
- **Meus lugares:** abas de texto "Lista | Mapa", filtros em pílulas e uma linha por lugar com miniatura arredondada.
- **Registrar:** botão central branco na navegação. Formulário em blocos escuros, na ordem onde → o quê → o que achou → fotos.

## Formulários (20/12/2026)
- O título de cada seção (o `legend` do `fieldset`) fica **dentro** do cartão cinza, com respiro antes do primeiro campo. No iPhone o Safari desenhava o título em cima da borda do cartão; agora ele é posicionado à parte, igual em todos os navegadores.
- Entre o rótulo e o campo há 0,5rem (antes 0,35rem, que ficava colado no celular).

## Telas novas (20/12/2026)
- **Explorar** (barra de baixo, entre Lugares e o botão central): abas Perto, Quero ir e Cidades. "Perto" lista por distância com botões Google Maps e Waze; "Cidades" agrupa em Comer e beber, Dormir, Visitar e fazer.
- **Amigos**: abas Recentes (feed, com "Recomendados para você" no topo) e Mapa (todos os lugares dos amigos, com filtros).
- **Lugares**: abas Lista, Mapa e Viagens. A viagem abre com o trajeto no mapa e os lugares numerados na ordem da visita (é uma sequência de verdade).
- **Detalhe do lugar**: dicas num bloco (Peça, Evite, Preço, Melhor horário, Outras observações), "Quero ir", Google Maps e Waze, recomendar e comentários.

## O que não copiamos do BeReal.
Foto dupla selfie + cena, horário obrigatório para postar, RealMojis, curtidas, "amigos de amigos" ou qualquer audiência pública (RF09), além do nome, da logo e da arte do app.

## UX que continua valendo
- A nota tem rótulo em palavras (Ruim, Fraco, Ok, Bom, Excelente).
- O tipo do lugar é escolhido tocando em chips com pictograma SVG de traço único, sem emoji.
- Áreas de toque de pelo menos 44 px, foco visível (anel branco de 2 px), contraste AA sobre o preto e respeito a `prefers-reduced-motion`.
- Estados do feed: carregando; sem amigos (com o formulário de pedido por e-mail exato ali mesmo); amigos sem registros; pedidos recebidos; offline ou erro (mostra a última cópia salva); sessão expirada (vai para o login sem apagar a fila); foto ausente ou com falha.

## Implementação
Angular em `frontend/`. Todo o CSS fica no global `frontend/src/styles.css`, sem estilos de componente, para respeitar a CSP `style-src 'self'`.

## Roteiro e Modo estrada (23/12/2026)
- **Roteiro** (tela da viagem, acima de "Lugares registrados"): mapa com a rota em traço preto contínuo (pelas estradas) ou pontilhado (estimativa em linha reta), paradas como círculos pretos numerados. Abaixo, as paradas agrupadas por dia numa "estrada": círculos numerados ligados por uma linha central tracejada, com a distância e o tempo de cada trecho escritos sobre ela. É uma sequência de verdade, por isso os números. Cada parada tem links de texto (Waze, Google Maps, Mapas no iPhone, Cheguei na estrada, Editar). Combustível num bloco recolhível; "No caminho" como lista com o km da estrada à esquerda.
- **Adicionar parada:** controle segmentado (Endereço | Quero ir | Onde estou) dentro de um cartão cinza.
- **Modo estrada:** tela cheia por cima da navegação. Cartão de topo com a próxima parada e a distância restante em numeral muito grande (o único elemento grande da tela, para ler de relance); avisos e chegada num cartão branco embaixo; Waze e Google Maps como pílulas no rodapé. Começa com um cartão explicando a tela acesa, a voz e a privacidade da posição.
- Continua sem cor de destaque: preto, branco e cinza também no mapa.
- **Modo estrada sem mapa (23/12/2026, pedido do usuário):** o mapa não ajudava (sem curvas nem detalhes; para isso, o Waze). No lugar, uma **estrada reta vertical**: embaixo a parada de onde se saiu, em cima a próxima; o asfalto é uma faixa da cor do texto com a faixa central tracejada, que **corre para baixo enquanto o carro anda** (mais rápido em três faixas de velocidade e parada quando o carro para); a parte já percorrida fica apagada; o carro é um círculo que sobe com a etiqueta "Você · 38%" (vira "Chegou"). Os lugares dos amigos ficam à direita, na altura certa do trecho, em cinza quando ficam para trás; o do aviso pulsa três vezes. Na chegada, o número da parada dá um "pop" único. Só `transform` anima (posição com transição linear de 1,1 s entre leituras do GPS, que chegam a cada ~1 s); com "reduzir movimento", nada anima e tudo pula direto para a posição. Funciona nos temas claro e escuro.

## Foto em tela cheia (26/12/2026)
- Na tela do lugar, a foto do carrossel continua igual; o toque abre o visualizador (no computador, o cursor vira lupa).
- Fundo preto nos dois temas, foto inteira (`contain`), contador "2/3" num selo de vidro à esquerda e X redondo de 44 px à direita, ambos abaixo do entalhe.
- Deslizar para o lado troca a foto; pinça ou toque duplo amplia; com a foto ampliada, o deslize lateral para e o dedo arrasta a foto.
- Puxar para baixo leva a foto junto e clareia o fundo até mostrar a tela por trás; soltando antes do ponto, a foto volta.
- Só `transform` anima (200 ms ao soltar, 160 ms de entrada); com "reduzir movimento", nada anima.
