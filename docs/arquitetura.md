# Arquitetura

Atualizada em 2026-12-19, para os requisitos de `docs/requisitos.md`.

## Stack definida pelo usuário
| Camada | Escolha |
|---|---|
| Linguagem | **Java 25** (LTS) |
| Framework | **Spring Boot 4** (Web, Security, Data JPA, Validation, Actuator) |
| Banco | **PostgreSQL**, na última versão estável compatível com o Amazon RDS (confirmar a versão exata ao criar o projeto) |
| Migrações | **Flyway** (`src/main/resources/db/migration/V1__*.sql`) |
| Containers | **Docker**: imagem multi-stage e `docker compose` para o ambiente local (app + Postgres) |
| Hospedagem | **AWS** |

## Demais escolhas
| Item | Proposta | Por quê |
|---|---|---|
| Build | Maven, Spring Boot buildpacks ou Dockerfile multi-stage; imagem final JRE enxuta, usuário não-root | Padrão do ecossistema Spring. |
| Fotos | **Amazon S3 privado**. O celular reduz a foto e a envia **ao backend**, que confere os magic bytes (JPEG/PNG/WebP), o tamanho máximo e só então grava com nome UUID. A leitura é por URL assinada de curta duração, gerada só para o dono e seus amigos | `docs/SECURITY.md` §3 (uploads). |
| Frontend | **Angular** (em `frontend/`, compilado no Docker) como **PWA** (Service Worker próprio + IndexedDB) no **mesmo domínio** da API (o Caddy serve `/` com os arquivos estáticos e repassa `/api/*` ao backend) | Instala no celular e registra offline (RF11); o mesmo domínio permite cookie `SameSite` e CORS fechado. |
| Mapa e busca | Leaflet + OpenStreetMap (Nominatim pelo backend, com cache e host fixo) | Gratuito; o host fixo evita SSRF. Dá para trocar por Amazon Location Service depois. |
| Rota de carro | openrouteservice (HeiGIT, plano grátis: 2.000 rotas/dia) pelo backend, com host fixo, chave só no servidor (`TRAVEL_ORS_API_KEY`) e rota guardada por viagem | Grátis e sem servidor de rotas próprio (o Brasil inteiro não cabe na EC2 atual). Sem chave, o celular estima em linha reta. Trânsito ao vivo e curva a curva ficam com o Waze/Google Maps. |
| Login | E-mail + senha com **Argon2id** (Spring Security), sessão em cookie `HttpOnly`, `Secure`, `SameSite=Lax`, CSRF e **rate limiting** no login e no cadastro. Nada de token em `localStorage` | `docs/SECURITY.md` §2. |
| Saúde | `/actuator/health` (só o status, sem detalhes) como `HEALTHCHECK` do container | O deploy só conclui com a versão nova saudável. |
| Configuração | Variáveis de ambiente; segredos no **SSM Parameter Store** (gratuito) | Nada de segredo no Git; Secrets Manager cobra por segredo. | |

## Segurança
Todo o código segue `docs/SECURITY.md`. Pontos específicos deste app:
- **Visibilidade (IDOR):** cada consulta filtra no servidor por dono **ou** amizade aceita (`WHERE usuario_id = :eu OR usuario_id IN (amigos aceitos de :eu)`); alterar e excluir, só o dono.
- **Respostas:** apenas DTOs; nunca expor e-mail de outros usuários, hash ou dados internos.
- **Offline:** a fila no IndexedDB guarda só registros e fotos, nunca credenciais. Se a sessão expirar, a fila espera um novo login.
- **Funções sociais (20/12/2026):** viagens, "Quero ir", comentários e lugares dos amigos usam a mesma regra (dono ou amigo aceito do dono, senão 404). Recomendação só chega a quem já pode ver o lugar, então nunca amplia a audiência. Comentários e recomendações têm limite por usuário (60 e 30 a cada 15 min), e criar viagem, 30. O SQL novo (`PlaceSocialStore`, `RecommendationService`) é todo parametrizado. Uma viagem de outra pessoa enviada num registro é ignorada (não recusa o registro, que sairia da fila do celular).

## API (resumo)
- Lugares: `GET/PUT/DELETE /api/places/{id}`, `GET /api/places` (meus), `GET /api/feed` (amigos, paginado), `GET /api/friends/places` (todos os lugares dos amigos, até 2000).
- Quero ir: `GET /api/saved`, `PUT/DELETE /api/saved/{placeId}`.
- Comentários: `GET/POST /api/places/{id}/comments`, `DELETE /api/comments/{id}`.
- Recomendações: `GET /api/places/{id}/recipients`, `GET/POST /api/recommendations`, `DELETE /api/recommendations/{id}`.
- Viagens: `GET/POST /api/trips` (lista as minhas e as que participo), `GET/PUT/DELETE /api/trips/{id}`; participantes: `POST /api/trips/{id}/members` (`login`: nome de usuário ou e-mail), `DELETE /api/trips/{id}/members/{userId}`.
- Roteiro: `POST /api/trips/{id}/stops` (nova parada; com `sourcePlaceId`, nome e posição vêm do lugar), `PUT/DELETE /api/trips/{id}/stops/{stopId}`, `PUT /api/trips/{id}/stops` (`ids` na nova ordem), `POST /api/trips/{id}/route` (rota pelas estradas). Todos devolvem a viagem inteira; só dono e participantes. `GET /api/trips/{id}` traz `stops` e `route` (esta só enquanto bate com as paradas).
- Conta: `POST /api/auth/login` recebe `login` (e-mail ou nome de usuário) e `password`; `PUT /api/me` (nome, nome de usuário, e-mail; `currentPassword` só ao trocar o e-mail); `PUT /api/me/password`.
- Foto de perfil: `PUT/DELETE /api/me/avatar` (devolve `/api/me` atualizado), `GET /api/avatars/{avatarId}`.
- Fotos, amizades, conta e busca de endereço: como antes (`/api/photos`, `/api/friendships`, `/api/me`, `/api/auth/*`, `/api/geo/*`).

## Sincronização offline
- Cada registro recebe um **UUID gerado no celular**. Se o envio for repetido, o servidor não duplica.
- A fila no IndexedDB é enviada quando o navegador volta a ficar online e também quando o app abre.
- **Conflito**: vale a última edição, pelo horário dela.
- **Para a estrada:** os lugares dos amigos, a lista "Quero ir" e as viagens ficam guardados no IndexedDB; "Perto de mim" e o guia da cidade calculam tudo no aparelho e funcionam sem sinal. Comentar, recomendar, salvar em "Quero ir" e criar viagem precisam de internet.

## Serviços da AWS (resumo)
- **EC2**: a máquina virtual onde tudo roda.
- **S3**: guarda arquivos (fotos e backups) de forma barata e durável.
- **SSM Parameter Store**: guarda senhas e chaves criptografadas, fora do código.
- **SSM Session Manager**: acesso ao terminal da máquina pelo console da AWS, sem abrir SSH.
- **IAM**: permissões. A EC2 recebe um papel que só acessa o bucket e os parâmetros do app.
- **VPC e Security Group**: a rede e o firewall da máquina (só 80/443 abertos).

## Implantação na AWS — opção B (escolhida: menor custo)
Uma única **EC2** com `docker compose`:
- **caddy**: HTTPS automático (Let's Encrypt), serve o PWA e repassa `/api/*` ao backend. Único container que publica 80/443.
- **app**: Spring Boot, com memória da JVM limitada (`-XX:MaxRAMPercentage`), sem porta publicada.
- **postgres**: dados num volume do disco (EBS), sem porta publicada.
- **Fotos**: bucket S3 privado (custo de centavos).
- **Backup**: `pg_dump` diário enviado ao S3, com retenção de 30 dias.
- **Acesso**: Security Group libera só 80/443; administração via SSM Session Manager (sem SSH aberto).
- **CI/CD**: GitHub Actions → imagem no ECR (ou GHCR, gratuito) → deploy na EC2.

### Custo estimado (confirmar na AWS Pricing Calculator)
| Item | Aproximado/mês |
|---|---|
| EC2 `t4g.small` (2 GB, ARM), necessária para Java + Postgres | ~US$ 12 |
| IPv4 público | ~US$ 3,60 |
| EBS gp3 20 GB | ~US$ 1,60 |
| S3 (fotos + backups) | < US$ 1 |
| **Total** | **~US$ 17** |

- Contas novas da AWS recebem créditos de entrada (plano gratuito) que cobrem os primeiros meses; depois passa a cobrar.
- Para reduzir ainda mais: `t4g.micro` (1 GB, ~US$ 6) com a JVM bem enxuta, ou uma instância *spot*.
- **Gatilho para revisar:** se passar de ~US$ 20/mês, reavaliamos a estratégia.
