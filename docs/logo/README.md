# Logo — Travel Vibe

Criada em 20/12/2026, inspirada no BeReal.: marca só com o nome, branco sobre preto, em letras grossas e minúsculas, terminando num ponto. Ela não copia o nome, a fonte nem a arte do BeReal:

- **As letras são desenhadas, não digitadas.** Cada letra é um traço da mesma espessura com pontas redondas, como faixa pintada no asfalto. Como não depende de nenhuma fonte, a logo aparece igual em qualquer aparelho e não tem problema de licença.
- **O ponto final é um alfinete de mapa** ("você está aqui"). É o único detalhe da marca, porque o app é justamente marcar onde você esteve.
- **Só preto e branco**, como o resto do app (`docs/design.md`).

## Versões

| Arquivo (`svg/`) | O que é | Onde usar |
|---|---|---|
| `wordmark-white.svg` | "travel vibe" + alfinete, branco, fundo transparente | Rodapé e topo sobre o fundo preto do app |
| `wordmark-black.svg` | O mesmo, em preto | Fundos claros (documentos, impressos) |
| `icon.svg` | Duas linhas ("travel" / "vibe"), fundo preto, cantos arredondados | Imagem para divulgar, documentos |
| `icon-square.svg` | O mesmo, quadrado sem cantos | Ícone do app (o celular arredonda sozinho) |
| `icon-maskable.svg` | O mesmo, com mais margem | Ícone `maskable` do PWA (Android corta em círculo ou gota) |
| `icon-light.svg` | Ícone invertido (preto sobre branco) | Fundos escuros onde o ícone preto sumiria |
| `monogram.svg` / `monogram-square.svg` | "tv" + alfinete | Favicon e tamanhos muito pequenos (até 64 px), onde o nome inteiro não se lê |

## Tamanhos prontos (`png/` e `favicon.ico`)

**Ícones** (`png/icons/`):
- `icon-square-192.png` e `icon-square-512.png`: PWA (`manifest.webmanifest`);
- `icon-maskable-192.png` e `icon-maskable-512.png`: PWA com `"purpose": "maskable"`;
- `icon-square-180.png`: `apple-touch-icon` (iPhone). Também há 167 (iPad Pro), 152 (iPad), 120 (iPhone antigo) e 1024 (loja/divulgação);
- `monogram-square-16/32/48/64.png`: favicons. O `favicon.ico` junta 16, 32 e 48;
- `icon-64…1024.png`, `icon-light-256/512.png`, `monogram-64/128/256.png`: usos gerais.

**Rodapé** (`png/footer/`): `wordmark-{white|black}-{altura}.png` com altura de 16, 20, 24, 32, 48 e 64 px, cada uma em 1x, `@2x` e `@3x` (telas retina). No rodapé do app, use **20 px ou 24 px de altura**, em branco, de preferência o SVG:

```html
<footer class="app-footer">
  <img src="logo/wordmark-white.svg" alt="Travel Vibe" height="20">
</footer>
```

Se for PNG, use `srcset`:

```html
<img src="logo/wordmark-white-20.png"
     srcset="logo/wordmark-white-20@2x.png 2x, logo/wordmark-white-20@3x.png 3x"
     alt="Travel Vibe" height="20">
```

## Onde está no app
- `frontend/public/icons/`: `favicon.svg`, `apple-touch-icon.png`, `icon-192/512.png`, `icon-maskable-192/512.png`; `frontend/public/favicon.ico`.
- `frontend/public/logo/wordmark-white.svg`: topo (22 px), login (44 px) e rodapé (16 px, 35% de opacidade).
- Se a logo mudar, copie os arquivos de novo e suba a versão do cache em `frontend/public/sw.js`.

## Regras de uso
- Mantenha uma margem livre em volta de pelo menos a altura do alfinete.
- Não use menos de 14 px de altura para o nome inteiro; abaixo disso, use o monograma "tv".
- Não mude as cores, não estique, não adicione sombra nem contorno.

## Como gerar de novo
Os arquivos saem de dois scripts (precisa de macOS, que desenha o SVG pelo AppKit):

```bash
python3 -I docs/logo/source/generate_svg.py
```

```bash
python3 -I docs/logo/source/export_png.py
```

Proporções (espessura, raio das letras, espaço entre elas, tamanho do alfinete) ficam nas constantes no início de `source/generate_svg.py`.
