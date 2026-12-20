# Travel Vibe

App pessoal (PWA mobile-first) para registrar lugares visitados em viagens de carro, com amigos e modo offline.

## Idioma
- **Todo o código em inglês**: pacotes, classes, métodos, variáveis, tabelas/colunas, endpoints, campos JSON, variáveis de ambiente, classes CSS, arquivos e comentários.
- Em **português do Brasil** só o que o usuário final lê (textos da tela, mensagens de erro da API) e a documentação em `docs/` e `README.md`.
- Migrações Flyway já aplicadas não são editadas (o `V1` antigo continua em português; o `V2` renomeia para inglês).

## Stack e comandos
- Java 25 + Spring Boot 4.2 (Maven Wrapper), PostgreSQL 19, Flyway, Docker Compose. Frontend em **Angular** em `frontend/` (standalone, signals, zoneless, `HashLocation`), compilado pelo Dockerfile e servido pelo Spring Boot; sem CDN. CSS só no global `frontend/src/styles.css` (a CSP bloqueia `<style>` inline). Desenvolvimento: `cd frontend && npm start` (proxy para a API em :8080).
- O `java` padrão da máquina é 21: exporte `JAVA_HOME=/Users/dev/Library/Java/JavaVirtualMachines/openjdk-25.0.2/Contents/Home` antes do Maven.
- Testes: `./mvnw test` (Testcontainers, precisa do Docker rodando).
- Rodar: `docker compose up -d --build` → http://localhost:8080.

## Regras
- `docs/SECURITY.md` é obrigatório em todo código (requisito do usuário).
- Antes de qualquer trabalho de interface, carregar a skill `frontend-design:frontend-design`.
- Decisões tomadas sem consultar o usuário vão para `docs/duvidas.md`; o andamento das tarefas fica em `docs/planejamento.md`.
- Nunca versionar nem copiar `.env`, senhas ou tokens. Não fazer commit/push nem criar recursos na AWS sem pedido explícito.
- O `AGENTS.md` da pasta pai descreve outro projeto (meufin, em Go); o Bloco 2 dele não vale aqui.

## Memória e continuidade

- A memória persistente deste projeto fica em `/Users/dev/Projects/obsidian-vault/Projects/travel-vibe-app/`.
- No início de uma tarefa relevante, leia `MEMORY.md` e `current-state.md`; abra arquivos de tópico somente quando forem necessários.
- Não carregue o vault inteiro. Busque primeiro com `rg` por termos exatos, nomes de classes, mensagens de erro e decisões.
- Atualize `current-state.md` ao concluir uma etapa relevante: objetivo, estado, arquivos alterados, testes, bloqueios e próximo passo.
- Registre decisões duráveis em `decisions/AAAA-MM-DD-titulo.md`, com contexto, alternativas, decisão e consequências.
- Salve apenas fatos reutilizáveis. Não copie transcrições, logs longos, código já versionado, segredos ou dados pessoais.
- Quando um fato mudar, corrija a nota antiga e registre a data; não deixe contradições ativas.
- Antes de encerrar uma sessão longa, crie um handoff curto em `sessions/AAAA-MM-DD-HHMM-handoff.md`.

## Compact Instructions

Ao compactar, preserve: objetivo atual, decisões e motivos, arquivos alterados, comandos/testes e resultados, erros ainda abertos, bloqueios, próximos passos e caminhos das notas relevantes. Descarte logs repetidos, tentativas já refutadas e conteúdo de arquivos que pode ser relido do disco.
