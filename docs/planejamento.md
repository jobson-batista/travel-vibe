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

## Decisões tomadas sem consulta
Estão em `docs/duvidas.md`.
