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
> **Desativada desde 20/12/2026**, por decisão do usuário: por enquanto, nada de revisão pela API da Anthropic. O workflow está desligado em *Actions → Revisão automática → Disable workflow*. Para religar, use *Enable workflow* e cadastre o segredo abaixo. O merge dos PRs é manual.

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

## Produção (https://tv.jobson.dev.br)
Roda numa EC2 `t4g.small` (ARM) em us-east-2 com `deploy/prod/docker-compose.yml`: Caddy (HTTPS do Let's Encrypt), o app e o Postgres. Só as portas 80 e 443 ficam abertas. Não há SSH: o acesso é pelo **SSM Session Manager** no console da AWS.

**Deploy automático:** cada merge na `main` roda o workflow **Deploy** (`.github/workflows/deploy.yml`). Ele faz assim:
1. roda todos os testes;
2. constrói a imagem ARM e envia ao ECR;
3. manda a EC2 rodar `deploy.sh` pelo SSM;
4. confere `https://tv.jobson.dev.br/actuator/health`.

Se o app novo não ficar saudável, o servidor volta à versão anterior e o workflow falha. O merge feito pelo revisor automático também dispara o deploy.

O GitHub entra na AWS por **OIDC**, sem chave guardada. O papel `travel-vibe-github-deploy` só aceita a branch `main` deste repositório e só pode:
- enviar imagem ao ECR;
- gravar em `deploy/` no bucket;
- rodar comando nesta instância.

As variáveis do repositório (Settings → Secrets and variables → Actions → Variables) são `AWS_REGION`, `AWS_DEPLOY_ROLE_ARN`, `ECR_REPOSITORY`, `DEPLOY_BUCKET` e `EC2_INSTANCE_ID`.

**Recursos AWS:** criados por `deploy/aws/setup.sh`, que pode ser rodado de novo sem estragar nada (`INSTANCE_ID=i-... ./deploy/aws/setup.sh`, com `aws login` antes). As permissões ficam em `deploy/aws/policies/`. O script cria:
- o repositório ECR;
- o bucket S3 privado, que só aceita HTTPS;
- a senha do banco no SSM Parameter Store, gerada sem passar pela tela;
- os papéis IAM;
- a regra de firewall;
- o IP fixo (Elastic IP).

A preparação da máquina (Docker, Compose, swap, atualizações de segurança e timer de backup) é feita uma vez com `deploy/prod/bootstrap.sh`.

**Backup:** todo dia às 03:30 (horário de Brasília), `backup.sh` envia ao bucket um dump do banco, guardado por 30 dias, e sincroniza as fotos. Para restaurar, abra um terminal pelo Session Manager e rode:
```bash
sudo -i; cd /opt/travel-vibe
aws s3 cp s3://<bucket>/backups/db/<arquivo>.dump - | docker compose exec -T db pg_restore -U travel -d travel --clean --if-exists
```

**DNS:** no Cloudflare, registro `A tv → 3.131.116.87`, só DNS (nuvem cinza). O IP é o Elastic IP da instância.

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
| `TRAVEL_PUSH_PUBLIC_KEY` · `TRAVEL_PUSH_PRIVATE_KEY` | vazias (notificações desligadas) | Par de chaves VAPID das notificações; gere com `deploy/scripts/push-keys.sh`. A privada é segredo |
| `TRAVEL_PUSH_SUBJECT` | `https://tv.jobson.dev.br` | Contato exigido pelos serviços de push (`mailto:` ou `https://`) |
| `TRAVEL_ORS_API_KEY` | vazia (rota em linha reta) | Chave grátis do openrouteservice para a rota pelas estradas no roteiro da viagem. É segredo; em produção vem do SSM (`/travel-vibe/ors-api-key`) |
| `TRAVEL_ORS_URL` · `TRAVEL_ORS_DAILY_LIMIT` | `https://api.heigit.org/openrouteservice` · `1800` | Endereço do serviço (só `https://`) e teto diário de cálculos, abaixo da cota grátis |

Valores inválidos impedem o app de subir, com mensagem clara.

## Dados de demonstração (planejador e Modo estrada)
Com o app rodando (`docker compose up -d`), crie contas e dados de teste:

```bash
node deploy/local/seed-demo.mjs
```

São três contas amigas (`demo_viajante`, `demo_bia`, `demo_caio`, com e-mail `@travel.test`), lugares no litoral do Ceará e do RN e duas viagens de `demo_viajante`: "Litoral leste: Fortaleza → Natal" (planejada, daqui a 20 dias) e "Hoje: Cumbuco e Lagoinha" (na estrada hoje). A senha é gerada na primeira vez e fica em `deploy/local/demo-accounts.local.txt` (fora do Git). Rodar de novo atualiza os mesmos dados.

- `--friend SEU_USUARIO`: Bia e Caio também mandam pedido de amizade para a sua conta, para ver os lugares deles no "No caminho" das suas viagens.
- `--remove`: apaga as contas de demonstração e tudo o que elas criaram.

Para testar o Modo estrada em casa, abra a viagem de hoje, toque em **Modo estrada** e em **Ver uma simulação do trajeto**: o ponto anda pela rota, avisa os lugares dos amigos e para em cada parada.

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
| `GET /api/challenges` · `POST /api/challenges` · `GET /api/challenges/{id}` · `POST /api/challenges/{id}/join` · `.../decline` · `.../leave` | Desafios do grupo: lista, cria (chama amigos ou pessoas das suas viagens), abre (só membros), entra, recusa, sai |
| `GET /api/places/{id}/thanks` · `POST /api/places/{id}/thanks` · `GET /api/me/thanks` · `PUT /api/me/thanks/seen` | "Valeu a dica": pode agradecer?, agradece (só amigo que usou a dica), agradecimentos recebidos (só a própria pessoa), marca como vistos |
| `GET /api/me/recap?year=2026` | Retrospectiva do próprio usuário no ano (sem o ano: o atual, ou o anterior em janeiro) |
| `GET /api/me/progress` · `PUT /api/me/achievements/seen` | Conquistas do próprio usuário: coleção (lugares, cidades, tipos, viagens, fotos), conquistas e quanto falta · marca as novas como vistas |
| `GET /api/push/key` · `PUT /api/push/subscription` · `POST /api/push/unsubscribe` | Notificações: chave pública do servidor · liga este aparelho (só serviços de push conhecidos) · desliga |
| `GET /api/friends/news` · `PUT /api/feed/seen` | Número no ícone Amigos (`requests` e `places`) · marca o feed como visto até `until` |
| `GET/POST /api/friendships` · `POST /api/friendships/{id}/accept` · `DELETE /api/friendships/{id}` | Amizades |
| `PUT /api/me/onboarding` | Marca as telas de boas-vindas como vistas (vale para todos os aparelhos) |
| `POST /api/support-messages` | Mensagem da tela Ajuda (`category`: `QUESTION`, `PROBLEM` ou `SUGGESTION`; `message` de 10 a 2000 caracteres) |
| `GET /api/geo/search?q=` · `GET /api/geo/reverse?lat=&lon=` | Busca de endereço (Nominatim) |
| `GET /actuator/health` | Saúde (público) |
