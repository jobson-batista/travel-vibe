# Estudo: progresso da viagem na Dynamic Island (23/12/2026)

**Pergunta do usuário:** dá para mostrar o progresso do Modo estrada naquela barra perto da câmera do iPhone, como o iFood faz com o pedido? Só estudo, nada foi implementado.

## Como o iFood faz
Aquilo é uma **Live Activity** (Atividade ao Vivo). Ela aparece na Dynamic Island (iPhone 14 Pro em diante) e na tela bloqueada nos outros iPhones. É feita com dois frameworks nativos da Apple: **ActivityKit**, que começa, atualiza e termina a atividade, e **WidgetKit/SwiftUI**, que desenha o conteúdo. Ela é atualizada pelo próprio app ou por push da Apple (APNs) com um token próprio de cada atividade.

## Resposta curta para o Travel Vibe
**Um PWA não consegue.** O Safari não oferece nenhuma API web para Live Activities, e não há proposta no W3C. Para isso o app precisaria de uma parte nativa para iOS.

## Opções

| Opção | O que mostra | Custo e esforço | Avaliação |
|---|---|---|---|
| 1. Continuar só PWA (como hoje) | Nada na ilha. Tela acesa com o Modo estrada aberto | Zero | É o que temos. Funciona com o app aberto no suporte do carro |
| 2. Notificações push que se atualizam | Notificação na tela bloqueada ("Cumbuco: faltam 12 km") | Já temos push; a posição teria de ir ao servidor | **Não recomendada:** quebra a regra de a posição não sair do celular, e o PWA parado no fundo não roda para calcular nada |
| 3. Truque do "Tocando agora" (Media Session API com áudio mudo) | Título e texto na tela bloqueada e um indicador de áudio na ilha | Pouco código | **Não recomendada:** toma a sessão de áudio e **para o Spotify/rádio do carro**, gasta bateria, a capa falha em várias versões do iOS e a Apple pode tratar como abuso |
| 4. App iOS "embrulhando" o PWA (Capacitor) + Live Activity | Ilha e tela bloqueada de verdade: próxima parada, km e barra de progresso | Conta Apple Developer (US$ 99/ano), Xcode, uma extensão de widget em SwiftUI, plugin de Live Activities (ex.: `@capgo/capacitor-live-activities`) e localização em segundo plano. Distribuição pelo TestFlight ou App Store | **Melhor caminho, se valer a pena.** O mesmo código Angular continua; só a ilha é nativa |
| 5. App nativo completo em Swift | Tudo, com o melhor resultado | Reescrever o app | Desproporcional para um app pessoal |

## Se um dia for fazer (opção 4), em resumo
1. Criar o projeto Capacitor apontando para o build do Angular (`frontend/dist`).
2. Adicionar no Xcode uma **Widget Extension** com o layout da Live Activity: compacta (nome da parada e km), expandida (barra de progresso igual à do Modo estrada) e tela bloqueada.
3. Ligar um plugin de Live Activities para chamar `start / update / end` a partir do TypeScript.
4. Atualizar a atividade **no próprio celular**, com localização em segundo plano (plugin de geolocalização com modo background). Assim a posição continua sem ir ao servidor e não precisa de APNs.
5. Revisar com o `docs/SECURITY.md`: permissões de localização "sempre", textos de privacidade da App Store e o que fica no aparelho.

**Pontos de atenção:** a Apple limita a frequência de atualizações e encerra a atividade depois de 8 horas (fica até 4 horas a mais na tela bloqueada); o app nativo precisa de revisão da App Store ou de TestFlight (builds de teste vencem em 90 dias); o custo de US$ 99/ano soma ao teto mensal da AWS (≈ US$ 8/mês).

## Fontes
- Issue que confirma que Live Activities só existem para apps nativos (ActivityKit/WidgetKit) e que não há especificação web: https://github.com/peetah-138/nfl-combo-planner/issues/92
- Recursos do PWA no iOS em 2026 (sem widgets nem Live Activities): https://www.mobiloud.com/blog/progressive-web-apps-ios/
- Apple, ActivityKit com push: https://developer.apple.com/documentation/activitykit/starting-and-updating-live-activities-with-activitykit-push-notifications
- Plugin Capacitor de Live Activities: https://capgo.app/de/docs/plugins/live-activities/getting-started/
- Media Session no iOS e falhas da capa: https://dbushell.com/2023/03/20/ios-pwa-media-session-api/ e https://bugs.webkit.org/show_bug.cgi?id=247043

As conclusões sobre PWA vêm de fontes secundárias; não achei um documento da Apple que fale de web apps e Live Activities diretamente.
