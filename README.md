# Travel Vibe

Registro dos lugares visitados em viagens: local (GPS ou busca), nota de 1 a 5, comentário e fotos. Amigos aprovados veem os lugares um do outro. Funciona sem internet e sincroniza quando a conexão volta.

- Requisitos: [docs/requisitos.md](docs/requisitos.md)
- Arquitetura: [docs/arquitetura.md](docs/arquitetura.md)
- Segurança (obrigatório): [docs/SECURITY.md](docs/SECURITY.md)
- Planejamento e status: [docs/planejamento.md](docs/planejamento.md)
- Decisões tomadas sem consulta: [docs/duvidas.md](docs/duvidas.md)

## Stack
Java 25 · Spring Boot 4.2 (Web MVC, Security, Data JPA, Session JDBC, Flyway, Actuator) · PostgreSQL 19 · PWA em Angular 22 (em `frontend/`, compilado no Docker) · Leaflet + OpenStreetMap · Docker.

## Rodar localmente
Pré-requisito: Docker Desktop aberto.

```bash
cp .env.example .env   # e troque TRAVEL_DB_PASSWORD
```

```bash
docker compose up -d --build
```

Abra http://localhost:8080 e crie uma conta.

Para parar:

```bash
docker compose down
```

Os dados ficam nos volumes Docker `travel-vibe_dados-db` e `travel-vibe_dados-fotos` (nomes antigos mantidos de propósito no `docker-compose.yml`, para não perder os dados). Para apagar tudo: `docker compose down -v`.

### Abrir no celular (mesma rede Wi-Fi)
O serviço `lan` (Caddy) publica o app com HTTPS em `https://TRAVEL_LAN_IP:8443`. O HTTPS é necessário porque, sem ele, o celular não libera GPS nem modo offline, e registrar um lugar não funciona. Defina no `.env` o IP deste computador na rede (`ipconfig getifaddr en0` no Mac) e suba com `docker compose up -d`. Se o IP mudar, atualize o `.env` e suba de novo.

O certificado é emitido por uma autoridade local do Caddy, então o celular precisa confiar nela uma vez:
- **iPhone:** abra `https://IP:8443/local-ca.crt` no Safari, ignore o aviso e permita baixar o perfil. Instale em Ajustes > Geral > VPN e Gerenciamento de Dispositivos. Depois ative em Ajustes > Geral > Sobre > Ajustes de Confiança de Certificados.
- **Android:** baixe o mesmo arquivo e instale em Configurações > Segurança > Mais configurações > Instalar certificado > Certificado de CA.

A cópia do certificado fica em `local-ca/` (fora do Git). Só o certificado público sai do container: a chave da autoridade fica no volume `caddy-data`. Para revogar, apague o volume e remova o perfil do celular.

### Desenvolvimento sem Docker para o app
Suba só o banco e rode o Spring Boot direto (precisa do JDK 25):

```bash
docker compose up -d db
```

```bash
set -a; . ./.env; set +a; ./mvnw spring-boot:run
```

Em outro terminal, rode o frontend Angular com recarga automática em http://localhost:4200 (as chamadas a `/api` vão para o Spring Boot na porta 8080). Precisa do Node 22.22+, 24.15+ ou 26:

```bash
cd frontend && npm ci && npm start
```

O código da interface fica em `frontend/`. O `src/main/resources/static/` não é versionado: o Dockerfile compila o Angular e copia o resultado para lá antes de gerar o jar. Todo o CSS fica em `frontend/src/styles.css`, porque a CSP bloqueia `<style>` inline.

### Testes
O backend tem testes unitários (regras de negócio, com Mockito, sem banco) e testes de integração (sobem um Postgres com Testcontainers, então precisam do Docker). O `verify` roda os dois e falha se a cobertura de linhas ou de desvios (if/else) ficar abaixo de 90%:

```bash
./mvnw verify
```

Só os testes unitários, rápidos e sem Docker:

```bash
./mvnw test -Dtest='!ApiIntegrationTest'
```

O frontend usa Vitest. Os testes cobrem as regras de `frontend/src/app/core/` (fila offline, sincronização, API, sessão, tema, distâncias e formatação) e falham abaixo de 90%:

```bash
cd frontend && npm test
```

Os relatórios de cobertura ficam em `target/site/jacoco/index.html` e `frontend/coverage/frontend/index.html`.

### Pipeline de testes
Todo pull request (e cada push na `main`) roda `.github/workflows/tests.yml` no GitHub Actions, com dois jobs: **Backend (Java)** (`./mvnw verify`) e **Frontend (Angular)** (`npm test` e `npm run build`). Os relatórios de cobertura ficam como artefatos da execução. Um terceiro job, **Revisor automático**, testa as regras do revisor abaixo sem chamar a API. Para impedir o merge com testes falhando, marque os jobs como obrigatórios em *Settings → Branches → Branch protection rules* da `main`.

### Revisão automática e merge
Quando o workflow **Testes** passa num pull request para a `main`, o `.github/workflows/review.yml` manda o diff ao Claude (`claude-opus-5-5`) junto com o `CLAUDE.md` e o `docs/SECURITY.md`. A revisão é publicada como comentário no PR. O merge é feito sozinho só quando:
- o revisor aprova;
- não aparece nenhum problema classificado como 🔴 (bloqueia) ou 🟠 (importante);
- o diff coube inteiro na revisão (até cerca de 400 mil caracteres);
- ninguém enviou commit novo depois dos testes.

Fora disso, o PR fica aberto com o comentário. A regra está em `.github/reviewer/review-pr.mjs` (`decide`).

Antes de funcionar, você precisa fazer duas coisas:
1. Cadastrar o segredo `ANTHROPIC_API_KEY` em *Settings → Secrets and variables → Actions*, com uma chave criada no Console da Anthropic.
2. Deixar o workflow na `main`, porque o GitHub só roda gatilhos `workflow_run` que já estão na branch principal.

Cada revisão custa poucos centavos de dólar, conforme o tamanho do diff. Só PRs de branches deste repositório são revisados, nunca de forks. O revisor sempre usa a versão do script que está na `main`, então um PR não consegue mudar como ele mesmo é revisado.

## Variáveis de ambiente
| Variável | Padrão | Uso |
|---|---|---|
| `TRAVEL_DB_URL` | `jdbc:postgresql://localhost:5432/travel` | URL JDBC do Postgres |
| `TRAVEL_DB_USER` | `travel` | Usuário do banco |
| `TRAVEL_DB_PASSWORD` | — (obrigatória) | Senha do banco |
| `TRAVEL_PORT` | `8080` | Porta interna do app |
| `TRAVEL_COOKIE_SECURE` | `true` | Cookies só via HTTPS. `false` apenas em desenvolvimento local |
| `TRAVEL_PHOTOS_DIR` | `./data/photos` (`/data/photos` no container) | Pasta das fotos |
| `TRAVEL_LOGIN_MAX_ATTEMPTS` | `5` | Erros de senha antes do bloqueio (1–100) |
| `TRAVEL_LOGIN_LOCKOUT` | `15m` | Duração do bloqueio e janela dos limites |
| `TRAVEL_FORWARD_HEADERS` | `none` | `native` atrás do Caddy (confia em `X-Forwarded-*`) |
| `TRAVEL_NOMINATIM_URL` | `https://nominatim.openstreetmap.org` | Serviço de busca de endereço (só `https://`) |
| `TRAVEL_NOMINATIM_USER_AGENT` | `travel-vibe-app/0.1` | Identificação exigida pela política do Nominatim |

Valores inválidos impedem o app de subir, com mensagem clara.

## Testar no celular
GPS, câmera, instalação e modo offline (service worker) só funcionam em **HTTPS** (ou em `localhost`). Pelo IP da rede local (`http://192.168…`) o app abre, mas sem esses recursos. Para testar no celular antes do deploy, use um túnel HTTPS para a porta 8080 e rode com `TRAVEL_COOKIE_SECURE=true`.

## API (resumo)
Todas as rotas `/api/**`, exceto csrf, signup e login, exigem sessão. Todo `POST/PUT/DELETE` exige o cabeçalho `X-XSRF-TOKEN` (valor de `GET /api/csrf`).

| Método e rota | Uso |
|---|---|
| `GET /api/csrf` | Token CSRF |
| `POST /api/auth/signup` · `POST /api/auth/login` · `POST /api/auth/logout` | Conta e sessão |
| `GET /api/me` | Usuário logado |
| `GET /api/places` · `GET/PUT/DELETE /api/places/{id}` | Meus lugares (PUT idempotente com UUID gerado no celular) |
| `PUT /api/places/{placeId}/photos/{photoId}` (campo multipart `file`) · `GET/DELETE /api/photos/{photoId}` | Fotos (JPEG/PNG/WebP, até 5 MB e 5 por lugar) |
| `GET /api/feed?before=&limit=` | Lugares dos amigos |
| `GET/POST /api/friendships` · `POST /api/friendships/{id}/accept` · `DELETE /api/friendships/{id}` | Amizades |
| `GET /api/geo/search?q=` · `GET /api/geo/reverse?lat=&lon=` | Busca de endereço (Nominatim) |
| `GET /actuator/health` | Saúde (público) |
