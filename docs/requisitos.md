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
| RF12 | **Perto de mim** (20/12/2026): pelo GPS, listar os lugares meus e dos amigos num raio escolhido (5, 20, 50 ou 200 km), do mais perto para o mais longe, com atalhos para o Google Maps e o Waze. Funciona offline com a última cópia salva. |
| RF13 | **Quero ir**: salvar lugares de amigos numa lista própria; eles ganham destaque no "Perto de mim" e podem ser filtrados. |
| RF14 | **Guia da cidade**: escolher uma cidade e ver tudo o que eu e meus amigos marcamos lá, ordenado pela nota e separado em comer, dormir e visitar. |
| RF15 | **Dicas curtas** no registro (opcionais): "peça", "evite", faixa de preço (1 a 4), melhor horário e outras observações (até 2000 caracteres). |
| RF16 | **Mapa dos amigos**: todos os lugares dos amigos num mapa, com filtro por amigo e por nota. |
| RF17 | **Viagens**: agrupar lugares numa viagem (nome, ida e volta), ver o trajeto no mapa na ordem da visita; os amigos aprovados também veem. |
| RF18 | **Recomendar para um amigo**: enviar um lugar com um recado; só para amigos que também podem ver o lugar (RF09). |
| RF19 | **Comentários** de amigos nos registros. Quem pode ver o lugar pode comentar; apaga o autor do comentário ou o dono do lugar. |
| RF20 | **Tema claro e escuro**, com um botão (switch) na Conta e no login; sem escolha, segue o tema do aparelho. |
| RF21 | **Foto de perfil** (20/12/2026): trocar e remover em Conta; aparece no topo, no feed, nos comentários e na lista de amigos. Sem foto, mostra a inicial do nome. |
| RF22 | **Nome de usuário** (20/12/2026): único, como o e-mail; pedido no cadastro. Dá para entrar com o e-mail **ou** com o nome de usuário. |
| RF23 | **Editar perfil** (20/12/2026): trocar nome, nome de usuário e e-mail (o e-mail pede a senha atual) e trocar a senha (encerra a sessão nos outros aparelhos). |
| RF24 | **Data e hora dos comentários** (20/12/2026): cada comentário mostra quando foi escrito ("hoje às 14:35", "ontem às 9:05", "12 jan às 18:20"). |
| RF25 | **Viagem com amigos** (20/12/2026): quem criou a viagem adiciona amigos pelo nome de usuário ou e-mail; eles registram os próprios lugares na viagem, e podem sair dela. |
| RF26 | **Convite de amizade pelo nome de usuário** (20/12/2026): o pedido de amizade aceita o nome de usuário (com ou sem `@`) ou o e-mail. A resposta é sempre a mesma, exista ou não a conta. |
| RF27 | **Boas-vindas** (20/12/2026): uma conta nova vê, uma vez, quatro telas curtas (registrar, offline, amigos e viagens, explorar), com "Pular" sempre à mão. Terminar ou pular vale para todos os aparelhos. |
| RF28 | **Ajuda** (20/12/2026): tela com perguntas frequentes (funcionam offline), botão para rever as boas-vindas e formulário "Fale com a gente" (dúvida, problema ou sugestão), guardado no banco. Sem internet, o rascunho fica no aparelho. |
| RF29 | **Número no ícone Amigos** (21/12/2026): soma os pedidos de amizade recebidos e ainda não respondidos com os lugares novos publicados pelos amigos desde a última vez que o usuário abriu a aba. |
| RF30 | **Horário do registro e da atualização** (21/12/2026): a tela do lugar mostra quando ele foi registrado e, se foi editado depois, quando foi atualizado (data e hora). |
| RF31 | **Notificações** (21/12/2026): quem ativar em Conta recebe uma notificação do sistema (Android, iPhone com o app na Tela de Início, computador) quando um amigo registra um lugar novo ou comenta num lugar seu. Vale por aparelho e pode ser desligado a qualquer hora. |
| RF32 | **Conquistas** (21/12/2026): em Conta, um bloco mostra lugares, cidades e tipos (x/10) e a próxima conquista ("Faltam 2 tipos"); a tela Conquistas lista todas, com progresso. São calculadas a partir dos lugares, inclusive os antigos, e contam variedade: o mesmo tipo no mesmo ponto conta uma vez e cada viagem conta até 10 lugares. Só o dono vê; uma conquista nova gera um aviso discreto e, se as notificações estiverem ligadas, uma notificação só para o dono. "Registro completo" (foto, nota e dica) aparece na tela do lugar. |
| RF33 | **Retrospectiva do ano** (21/12/2026): "Seu 2026 na estrada", aberta por Conta ou Conquistas, com lugares, cidades, viagens, tipo favorito, lugar mais bem avaliado, amigo com quem mais viajou (só amigos aceitos) e conquistas do ano. Cada cartão pode virar imagem e ir para o compartilhamento do celular, por escolha do usuário. Com menos de 3 lugares no ano, mostra quantos faltam. Sem distância. |
| RF34 | **Desafio do grupo** (21/12/2026): na tela Amigos, alguém cria uma meta coletiva ("o grupo registra 20 lugares em janeiro") e chama amigos ou pessoas das suas viagens; quem aceita entra e seus lugares visitados no período enchem uma barra comum. Cooperativo: sem ranking, sem perdedor, sem prêmio individual e sem mostrar quanto cada um colocou. Pode recusar o convite ou sair; o que já contou continua contando. Notifica só o convite e a meta batida (uma vez). |
| RF35 | **Valeu a dica** (21/12/2026): quem guardou, recomendou ou foi por indicação a partir do lugar de um amigo pode agradecer com um toque. Só quem registrou o lugar vê, na Conta; não há curtida nem contador públicos. No máximo uma notificação por dia, com o resumo dos agradecimentos. |
| RF36 | **Roteiro da viagem** (23/12/2026): a viagem pode ser planejada antes de sair. Dono e participantes adicionam paradas (busca de endereço, "Quero ir", onde estou agora ou "Adicionar à viagem" na tela de um lugar), escolhem o dia, escrevem uma observação curta, mudam a ordem e tiram paradas (até 50). Quem vê a viagem vê o roteiro. A fase sai das datas: planejada, na estrada, feita. Um lugar registrado na viagem a até 300 m de uma parada a marca como visitada. |
| RF37 | **Rota, combustível e "No caminho"** (23/12/2026): o roteiro mostra a rota de carro no mapa, a distância e o tempo de cada trecho, de cada dia e do total, com aviso para dia com mais de 8 horas de direção. Sem o serviço de rota, mostra uma estimativa em linha reta. O usuário informa consumo, preço do litro e quantas pessoas dividem, e vê o custo. "No caminho" lista os lugares dos amigos e do "Quero ir" a até 5 km da rota, na ordem da estrada, com "Parar aqui", que põe o lugar na posição certa do roteiro. |
| RF38 | **Abrir no Waze, Google Maps ou Mapas** (23/12/2026): cada parada tem links para navegar até ela no Waze, no Google Maps e, no iPhone, no Mapas; cada dia abre inteiro no Google Maps (em partes, quando tem muitas paradas). |
| RF39 | **Modo estrada** (23/12/2026): tela cheia com o mapa seguindo o celular, a próxima parada com distância, tempo e hora de chegada, tela acesa e aviso por voz e na tela 3 km antes de um lugar de amigo perto da estrada. Ao chegar a uma parada, oferece "Cheguei: registrar". Sem instruções de curva (para isso, Waze ou Google Maps). A posição não sai do celular. Há uma simulação do trajeto para testar em casa. **Mudança (23/12/2026):** o mapa saiu; o progresso aparece numa estrada reta animada, da parada anterior à próxima, com os lugares dos amigos marcados ao longo dela. |
| RF40 | **Foto em tela cheia** (26/12/2026): na tela do lugar, tocar numa foto abre a foto inteira em fundo preto. Dá para deslizar entre as fotos, ampliar com pinça ou toque duplo (até 3 vezes), arrastar a foto ampliada e fechar no X, deslizando para baixo, com o Voltar do celular ou com Esc. Funciona offline com as fotos já vistas e com as que ainda estão na fila. |

## Pontos em aberto
- Tecnologias (frontend, backend, banco, armazenamento das fotos) e onde hospedar.
- Provedor de mapa e de busca de endereços (Google Maps, OpenStreetMap…), que influi no custo.
- Limite de fotos por registro e de tamanho de cada foto.
- Se dá para editar ou excluir um registro e desfazer uma amizade.
- O que fazer quando o mesmo registro for editado em dois aparelhos enquanto estiverem offline.
