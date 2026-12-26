# Planejamento do desenvolvimento

Status: ⬜ pendente · 🔄 em andamento · ✅ concluída

Meta desta fase: o app rodando **localmente** (`docker compose up`). O deploy na AWS fica para depois (tarefa 12).

| # | Tarefa | Status |
|---|---|---|
| 1 | Esqueleto: Spring Boot 4 + Java 25 + Maven Wrapper, `docker-compose.yml` (Postgres), Flyway, `.env.example`, `.gitignore` | ✅ |
| 2 | Esquema do banco (Flyway V1): usuários, lugares, fotos, amizades | ✅ |
| 3 | Segurança base: Spring Security com sessão em cookie, CSRF, cabeçalhos (CSP, HSTS…), erros genéricos, CORS fechado | ✅ |
| 4 | Autenticação: cadastro, login, logout, `/api/me`, Argon2id, limite de tentativas | ✅ |
| 5 | Lugares: CRUD com UUID do cliente (idempotente), validação, só o dono altera | ✅ |
| 6 | Fotos: upload com checagem de magic bytes e tamanho, armazenamento local, leitura autorizada (o S3 entra na tarefa 12) | ✅ |
| 7 | Amizades: pedir, aceitar, recusar, desfazer, listar; feed dos amigos | ✅ |
| 8 | Busca de endereço: proxy para o Nominatim com host fixo, cache e limite | ✅ |
| 9 | Frontend PWA: login/cadastro, registrar (GPS ou busca), lista/mapa com filtros, feed, amigos | ✅ |
| 10 | Offline: Service Worker + fila no IndexedDB, sincronização ao voltar a conexão | ✅ |
| 11 | Dockerfile multi-stage, app completo no compose, testes de integração, README | ✅ |
| 11b | Refatoração: todo o código em inglês (Flyway V2 renomeia o esquema) | ✅ |
| 11c | Feed de amigos com a referência BeReal. adaptada à identidade de placas (só frontend; ver `docs/design.md`) | ✅ |
| 11d | Frontend reescrito em Angular 22 com o visual escuro inspirado no BeReal. (todas as telas; build no Docker) | ✅ |
| 11e | Logo, versão da build no rodapé, tema claro/escuro e funções de viagem: Perto de mim, Quero ir, guia da cidade, dicas, mapa dos amigos, viagens, recomendações e comentários (RF12–RF20) | ✅ |
| 11f | Foto de perfil: trocar e remover em Conta, exibida no topo, feed, comentários e amigos (RF21) | ✅ |
| 11g | Nome de usuário único, login por e-mail ou usuário e tela Editar perfil com troca de senha (RF22–RF23) | ✅ |
| 11h | Data e hora nos comentários e participantes na viagem (RF24–RF25) | ✅ |
| 11i | Testes unitários das regras de negócio (backend e frontend) com cobertura mínima de 90% e pipeline de testes nos pull requests | ✅ |
| 11j | Revisão automática dos PRs pelo Claude depois dos testes, com merge automático quando aprovado | ✅ (falta cadastrar o segredo `ANTHROPIC_API_KEY`) |
| 12 | Deploy na AWS (EC2 + ECR + S3 + SSM + Caddy) em https://tv.jobson.dev.br, com deploy automático a cada merge na `main` | ✅ (20/12/2026) |
| 12b | Fotos no S3 em vez do disco da EC2 | ⏸️ |
| 13 | Convite de amizade pelo nome de usuário, além do e-mail (RF26) | ✅ (20/12/2026) |
| 14 | Boas-vindas (onboarding) para contas novas e tela Ajuda com perguntas frequentes, rever a introdução e formulário salvo no banco (RF27–RF28) | ✅ (20/12/2026) |
| 15 | Correção do campo de data no iPhone e campo "Outras observações" nas dicas (RF15) | ✅ (21/12/2026) |
| 16 | Número de novidades no ícone Amigos: pedidos de amizade e lugares novos dos amigos (RF29) | ✅ (21/12/2026) |
| 17 | Horário do registro e da atualização do lugar (RF30) e notificações push de lugares novos e comentários (RF31) | ✅ local (21/12/2026); produção precisa das chaves no SSM |
| 18 | Gamificação, subtarefa 1: conquistas derivadas e progresso (RF32) | ✅ local (21/12/2026), aprovada pelo usuário |
| 19 | Gamificação, subtarefa 2: retrospectiva do ano (RF33) | ✅ local (21/12/2026), aprovada pelo usuário |
| 20 | Gamificação, subtarefa 3: desafio coletivo do grupo (RF34) | ✅ local (21/12/2026), aprovada pelo usuário |
| 21 | Gamificação, subtarefa 4: "Valeu a dica" (RF35) | ✅ local (21/12/2026), aprovada pelo usuário |
| 22 | Planejador, parte 1: paradas da viagem planejada, por dia, vindas do Quero ir, de amigos ou da busca (RF36) | ✅ local (23/12/2026) |
| 23 | Planejador, parte 2: rota de carro (distância e tempo por trecho e por dia), combustível e "No caminho" (RF37) | ✅ local (23/12/2026); rota pelas estradas precisa da chave `TRAVEL_ORS_API_KEY` |
| 24 | Navegação, parte 1: abrir cada trecho no Waze, Google Maps ou Mapas da Apple (RF38) | ✅ local (23/12/2026) |
| 25 | Navegação, parte 2: "Modo estrada" no app (posição no mapa, próxima parada, avisos de lugares de amigos, "Cheguei") (RF39) | ✅ local (23/12/2026) |
| 26 | Navegação, parte 3 (opcional): instruções de curva por voz e recálculo de rota | ⏸️ adiada pelo usuário (23/12/2026), decidir depois de usar na estrada |
| 27 | Modo estrada: trocar o mapa por uma estrada de progresso animada (RF39) | ✅ local (23/12/2026) |
| 28 | Estudo: progresso na Dynamic Island do iPhone | ✅ estudo em `docs/estudos/dynamic-island.md`; implementação só se o usuário decidir (exige app nativo) |
| 29 | Foto em tela cheia na tela do lugar: deslizar, ampliar até 3 vezes e fechar pelo X, deslizando para baixo ou com o Voltar (RF40) | ✅ local (26/12/2026); falta testar no celular |
| 30 | Imagens da retrospectiva: espaço entre as estrelas e o endereço do site (RF33) | ✅ local (26/12/2026) |

## Planejador de viagens e navegação (proposta de 23/12/2026; tarefas 22–25 aprovadas e feitas no mesmo dia, 26 adiada)

### Ideia geral
Hoje a viagem só existe **depois**: agrupa os lugares já registrados e liga os pontos com linha reta. A proposta é a viagem existir também **antes** (planejamento) e **durante** (na estrada), e virar lembrança depois, como hoje. Uma viagem só, em três fases:

- **Planejada** (antes da data de ida): lista de paradas por dia, rota, tempo e custo.
- **Na estrada** (entre ida e volta): "Modo estrada" e "Cheguei" em cada parada.
- **Feita** (depois da volta): igual a hoje. Paradas visitadas viram lugares registrados.

A fase sai das datas da viagem; não há campo novo de status.

### Parte 1 — paradas (tarefa 22)
- Tabela nova `trip_stops`: viagem, posição, dia (opcional), nome, latitude, longitude, observação curta (até 200), lugar de origem (opcional), quem adicionou, lugar registrado quando visitada (opcional). Máximo de 50 paradas por viagem.
- **De onde vem uma parada:** "Adicionar à viagem" na tela de um lugar (meu, de amigo ou do Quero ir); busca de endereço (o proxy do Nominatim que já existe); "Minha posição"; tocar no mapa.
- Nome e coordenadas são **copiados** na hora; se a amizade acabar, a parada continua, mas sem link para o lugar do ex-amigo.
- Reordenar (subir/descer, sem arrastar no começo), mudar de dia, apagar. Ponto de partida = primeira parada.
- **Quem edita:** dono e participantes (regra que já existe). Quem vê: quem já vê a viagem.
- **Offline:** a viagem planejada fica no IndexedDB e abre sem sinal; editar exige internet (como criar viagem hoje).
- **"Cheguei"** numa parada abre o registro já preenchido (nome, posição, viagem) e liga a parada ao lugar criado.

### Parte 2 — rota, custo e "No caminho" (tarefa 23)
- **Serviço de rota:** openrouteservice (HeiGIT), plano grátis Standard: 2.000 rotas por dia e 40 por minuto. Endereço novo `api.heigit.org/openrouteservice/v2/directions` (o antigo foi desligado em setembro de 2026).
- A chave fica **só no servidor** (`TRAVEL_ORS_API_KEY`, no `.env` e no SSM em produção), como o Nominatim: o celular chama `POST /api/trips/{id}/route`, o servidor chama o openrouteservice com host fixo, valida as coordenadas, limita por usuário (ex.: 30 cálculos por hora) e guarda o resultado (`trip_routes`, com um hash das paradas). Só recalcula quando as paradas mudam. A CSP continua `connect-src 'self'`.
- **Mostra:** a rota pelas estradas no mapa; distância e tempo de cada trecho, de cada dia e do total; aviso quando um dia passa de, por exemplo, 8 horas de direção.
- **Combustível:** o usuário informa consumo (km/l) e preço do litro; a conta é feita no celular, dividida pelo número de participantes, se quiser. Os valores ficam no aparelho.
- **"No caminho"** (a parte que o Waze não tem): lugares dos amigos e do meu Quero ir a até 5 km da rota, na ordem em que aparecem na estrada, com nota e dica, e um botão para virar parada. Calculado no celular com os dados que já ficam no IndexedDB, então funciona offline.
- Se o serviço falhar ou acabar a cota: linhas retas, como hoje, com o aviso "Rota pelas estradas indisponível agora".

### Parte 3 — abrir no Waze ou no Google Maps (tarefa 24)
- Em cada parada e em cada trecho: "Ir com Waze", "Google Maps" e, no iPhone, "Mapas".
- Waze recebe **só o destino** (o link dele não aceita paradas intermediárias). Google Maps aceita algumas paradas pelo link (o limite varia no celular); para o dia inteiro, o app manda o dia em trechos.
- Custo zero, sem chave, e o motorista ganha trânsito ao vivo, radares e alertas, que o app não teria como oferecer.

### Parte 4 — "Modo estrada" (tarefa 25)
- Tela cheia com o mapa seguindo a posição (GPS do navegador, só com o app aberto), a rota da viagem, a próxima parada com distância e tempo restantes pela rota.
- Tela acesa enquanto o modo estiver ligado (Screen Wake Lock, que existe no Chrome e no Safari do iPhone 16.4+).
- **Avisos por voz e na tela** (fala do próprio aparelho, pt-BR): "Em 3 km, Pastel do Zé, nota 5, dica da Ana". Um aviso por lugar, pode ser silenciado.
- Ao chegar a uma parada (até ~150 m): "Cheguei" → registrar.
- A posição **nunca sai do celular**: nada é enviado ao servidor durante o modo estrada.
- Offline: rota e lugares do IndexedDB funcionam; o mapa mostra só os trechos já vistos antes (regra do OpenStreetMap, ver abaixo).

### Parte 5 — curva a curva por voz (tarefa 26, opcional)
- As instruções viriam do openrouteservice ("vire à direita na BR-116"), lidas em voz alta pelo celular; saindo da rota, recálculo (precisa de sinal e gasta cota).
- **Por que é opcional:** sem trânsito, sem radar, sem alertas da comunidade, e o navegador para de acompanhar quando a tela apaga ou o app vai para segundo plano (principalmente no iPhone). Seria um Waze pior. A recomendação é ficar nas partes 3 e 4 e decidir esta depois de usar na estrada.

### Fora do escopo (e por quê)
- **Trânsito ao vivo, polícia, acidente, buraco:** o Waze depende de milhões de motoristas; com um grupo de amigos não haveria dado.
- **Baixar mapa para usar sem sinal:** a política dos tiles do OpenStreetMap proíbe baixar áreas antecipadamente (bloqueio sem aviso). A alternativa seria hospedar o mapa do Brasil (vários GB) e trocar o Leaflet por um mapa vetorial: mais custo e uma dependência pesada. Fica para depois, se a falta de mapa na estrada incomodar.
- **Servidor de rotas próprio** (OSRM, Valhalla): o Brasil inteiro precisa de bem mais memória do que a EC2 atual; estoura o teto de ~US$ 20/mês.

### Segurança (`docs/SECURITY.md`)
- Paradas: editar só dono e participantes (`WHERE trip_id = ? AND` membro); "Adicionar à viagem" a partir de um lugar só se quem adiciona pode ver esse lugar; resposta igual para id inexistente e sem acesso.
- Rota: chave só no servidor, host fixo, até 50 coordenadas validadas (latitude e longitude dentro da faixa válida), limite por usuário, erros genéricos, nada de coordenadas nos logs.
- Modo estrada: posição só no aparelho; link do Waze/Google montado com coordenadas, nunca com nome ou dado pessoal.
- Sem biblioteca nova: decodificar a linha da rota, distância até a rota e voz são feitos com código próprio e APIs do navegador.

### Ordem sugerida
22 → 23 → 24 → 25, uma por vez, com revisão do usuário entre elas (como na gamificação). A 26 só depois de testar as anteriores na estrada.

## Decisões tomadas sem consulta
Estão em `docs/duvidas.md`.
