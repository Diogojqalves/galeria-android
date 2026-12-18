# Galeria — QA final no emulador (v2)

- 2026-12-17, emulator-5554 (AVD moto_g77, API 34, 1272x2772 @440 dpi, SD `0000-0000`, navegação por gestos, en-US)
- APK debug (Galeria/app/build/outputs/apk/debug/app-debug.apk, 16:21), instalado com tools/install-and-launch.sh + READ_MEDIA_IMAGES/VIDEO + ACCESS_MEDIA_LOCATION
- Vídeos de teste: `DCIM/Camera/VID_test1.mp4` (5,7 s, interno) e `SD DCIM/Camera/VID_sd1.mp4` (7,9 s), gravados com screenrecord
- Screenshots: `tests/screenshots/v2-*.png`
- **Sem crashes**: `logcat -b crash` vazio no fim de todos os grupos.

## Resultados

| # | Teste | Resultado | Evidência |
|---|---|---|---|
| 1 | Ícone no launcher | PASS | v2-02-launcher-crop: ícone adaptativo (moldura de foto, montanhas, fundo azul/roxo) na gaveta de apps |
| 2 | Vídeos: grelha / filtro / leitor / Info / Reciclagem | PASS (notas) | ▶ + "0:08"/"0:06" com 4 colunas (v2-04). Com 6+ colunas só aparece o ▶ e o distintivo SD desaparece (de propósito, `compact`). Tipo: Vídeos → 2, Fotos → 30 imagens, Todos → 32 itens. O leitor reproduz automaticamente; Pausa/Reproduzir funcionam; tocar na barra procura (0:01); Desativar/Ativar som alterna; ao deslizar para uma foto não fica nenhum player ativo (dumpsys audio); Info → "Duração". Eliminar vídeo → diálogo do sistema "move this video to trash" → Reciclagem "30 dias restantes", reproduz no visualizador do lixo → Restaurar → `is_trashed=0`. O snackbar diz "1 foto restaurada" para um vídeo (BUG-5) |
| 3 | Cortar vídeo | PARCIAL | Interno: 1,6–4,9 s → `VID_test1_cortado_20261217_162935.mp4`, DCIM/Camera, external_primary, duration 3352 ms (era 5754). SD: `VID_sd1_cortado_20261217_163019.mp4`, volume 0000-0000, 5179 ms (era 7950). **DATE_TAKEN ≠ original** (BUG-2). **Arrastar as pegas a partir da borda do ecrã dispara o gesto de voltar e fecha o ecrã** (BUG-3) |
| 4 | Folha de partilha | PASS | Visualizador: "Partilhar 1 imagem", interruptor "Remover localização", Gmail, Add to Maps, Bluetooth, Drive, Messages, Nearby Share, Print, Search image, Upload to Photos, "Mais opções" (v2-10). Multisseleção foto+vídeo: "Partilhar 2 itens", inclui YouTube; Mais opções → ChooserActivity "Sharing 2 files". Remover localização → Messages: `cache/share/…_IMG_20261111_101010.jpg` sem GPSInfo (Make/Model/DateTime/Orientation mantidos) |
| 5 | Atualização em tempo real | PASS | `content delete` da foto 1000000059 com a grelha aberta → desaparece em ≤1 s, scroll mantido. Push + `scan_volume` de NEW_live1.jpg → aparece (34 itens). Visualizador aberto em NEW_live1 + delete externo → passa para o vizinho. Home → delete externo → voltar → 33→32 itens |
| 6 | Favoritos | PASS (nota) | Coração fica preenchido (v2-13), tile Favoritos "1 item" → ecrã mostra a foto; desmarcar → "Sem favoritos". A11y: o botão não expõe estado (checked=false, o rótulo continua "Favorito") |
| 7 | Visualizador | PASS (nota) | Deslizar para baixo fecha. ⋮: Copiar para álbum, Mover para álbum, Definir como, Abrir com, Apresentação, Mudar o nome, Detalhes. Definir como → chooser (Photos/Wallpaper/Contacts). Apresentação avança (Screenshot → IMG_20261212) e pára ao tocar, mas volta à foto inicial em vez de ficar na atual (BUG-6). Mudar o nome → diálogo do sistema "modify" → `Screenshot_20261216_221000_ren.jpg` |
| 8 | Álbuns | PASS | Mudar o nome DataTeste2 → DataTeste3 (consentimento para 2 fotos; `relative_path=Pictures/DataTeste3/`). Ocultar álbum → sai de Álbuns e de Imagens (32→30); Definições › Álbuns ocultos lista todos com interruptores, desativar → volta. Ordenar: Personalizado/Nome/Número de itens/Mais recente; Nome ordena alfabeticamente; "Editar ordem personalizada" abre com Subir/Descer |
| 9 | Pesquisa | PASS | "dezembro" → 17 resultados, "videos" → 4, "Viagens" → 5, "novembro" → 4 |
| 10 | Intents externos | PASS | VIEW image/jpeg → resolver → Galeria → `ExternalViewerActivity` (Editar/Partilhar/Eliminar). EDIT → Galeria → editor. PICK image/* → `PickerActivity` só com imagens; escolher uma termina a atividade |
| 11 | Editor v4 | FALHA (emoji) | Ajustar Brilho +77 aplicado, Texto "Ola Galeria" estilo Fundo vermelho movido para baixo, tudo guardado na cópia (v2-25). GPS e DateTimeOriginal mantidos na cópia (a correção do BUG-2 v1 confirmou-se), DATE_TAKEN da cópia = original. **Emoji: o seletor abre e fecha, mas o emoji não aparece nem no ecrã nem no ficheiro guardado** (BUG-1, v2-26/28/29) |
| 12 | Crashes | PASS | Nenhum crash ou FATAL |

## Bugs (por gravidade)

**BUG-1 (Alta) — Os emojis são invisíveis (não aparecem no editor nem no ficheiro guardado)**
- Passos: abrir uma foto → Editar → deslizar a barra de ferramentas para a esquerda → Emoji → tocar em 😀 (ou ❤️).
- Esperado: o emoji aparece no centro, pode ser arrastado, fica na cópia.
- Real: o seletor fecha e o Desfazer fica ativo (o item foi criado), mas não se vê nada. Guardar → o ficheiro não tem emoji.
- Causa provável: `EditorViewModel.addEmoji` cria `OverlayItem(…, emoji = true, color = 0, …)`. `drawItem` usa `item.color` (0 = ARGB totalmente transparente) como cor do Paint, e os glifos a cores dos emojis respeitam o alfa do Paint. Usar uma cor opaca (por ex. `Color.WHITE`/`0xFF000000.toInt()`) para emojis, no ecrã e no render final.

**BUG-2 (Média) — O vídeo cortado não mantém a data de captura da original**
- Passos: cortar VID_test1.mp4 → `content query --uri content://media/external/video/media --projection _display_name:datetaken`.
- Real: original `datetaken=1797524680000`, cópia `1797524975000` (hora do corte). O mesmo no SD (1797524691000 → 1797525019000). A cópia fica ordenada/agrupada pela hora do corte.
- `VideoStore` põe DATE_TAKEN no insert, no update IS_PENDING=0 e num update a seguir, mas o MediaProvider volta a calculá-lo a partir do `creation_time` do MP4 escrito pelo Transformer. Escrever o tempo de criação no próprio MP4 (metadata de timestamp do Mp4Muxer / `Mp4TimestampData` com a data da original), ou voltar a definir DATE_TAKEN depois de o scan terminar.

**BUG-3 (Média) — As pegas do corte de vídeo estão na zona do gesto de voltar**
- Passos (navegação por gestos, a predefinição do moto g77): Cortar vídeo → arrastar a pega esquerda a partir de x≈60 px (ou a direita a partir de x≈1210).
- Real: o sistema trata o arrasto como "voltar" e o ecrã de corte fecha sem aviso (perdendo a seleção). Só funciona se se começar a arrastar a x≥82 / x≤1188.
- Correção: `Modifier.systemGestureExclusion()` nas pegas/timeline, ou margem horizontal na timeline.

**BUG-4 (Baixa/UX) — Texto e Emoji ficam escondidos na barra de ferramentas do editor**
- Com 1272 px só se vêem ✕, ↶, Recortar, Rodar, Ajustar, Desenhar (este cortado na borda). Texto e Emoji só aparecem depois de deslizar a barra (scrollable [768..1266]) e não há indicação de que existe mais. Há muito espaço vazio entre ↶ e as ferramentas: alinhar/distribuir as 7 ferramentas para caberem todas (cerca de 66 dp cada).

**BUG-5 (Baixa) — O snackbar diz "1 foto restaurada" ao restaurar um vídeo** (deve dizer "1 vídeo restaurado"/"1 item restaurado").

**BUG-6 (Baixa) — A Apresentação, ao parar, volta à foto onde começou** em vez de ficar na foto que estava a ser mostrada.

**BUG-7 (Baixa, a11y) — O botão Favorito não expõe o estado** (`checked=false`, o rótulo continua "Favorito" depois de marcar). Usar `toggleable`/stateDescription ("Remover dos favoritos").

## Notas
- O leitor de vídeo inicia logo a reprodução quando se abre um vídeo (comportamento da Samsung: mostra ▶ e espera pelo toque). Pode gastar dados/bateria; considerar uma opção nas Definições.
- Com 6 ou 8 colunas o distintivo SD e a duração dos vídeos ficam escondidos (só o ▶). É uma decisão de design, mas a diferença SD/interno perde-se.
- Os vídeos do screenrecord não têm faixa de áudio, por isso o som (mute) só foi verificado na interface.
- Os seletores do sistema estão em inglês porque o locale do emulador é en-US.

## Estado deixado
Emulador a correr, retrato, modo noturno desligado, app aberta. Dados novos: 2 vídeos + 2 `_cortado_`, `Screenshot_20261216_221000_ren.jpg` (nome mudado), álbum DataTeste3 (antes DataTeste2), 2 cópias `_editado_` no SD. Eliminadas por `content delete`: as 2 fotos de `Pictures/Teste` e NEW_live1.jpg. Colunas da grelha mudadas para 4 nas Definições.

## Release verification (Galeria-release.apk, R8 + assinado) — 2026-12-18

| # | Verificação | Resultado | Evidência |
|---|---|---|---|
| 1 | BUG-1 emoji | PASS | 😀 visível no editor (v3-02-emoji); ficheiro guardado `SD DCIM/Camera/IMG_20261112_121212_editado_20261218_102023.jpg` contém o emoji, o texto "Release" e o ajuste de brilho (v3-03-emoji-saved) |
| 2 | BUG-4 barra do editor | PASS | Em retrato cabem ✕, ↶, Recortar, Rodar, Ajustar, Desenhar, Texto, Emoji, sem scroll (v3-01-crop) |
| 3 | BUG-2 data do corte | PASS | `VID_test1_cortado_20261218_102236.mp4`: datetaken=1797524680000, igual ao original; duração 3886 ms |
| 4 | BUG-3 pega do corte vs gesto de voltar | PASS (nota) | A timeline tem agora margem (x 55–1217). Arrastar a pega a partir de x=62 move o início (0:01.8) sem disparar o voltar. Um arrasto que comece na margem preta (x≈45, fora da pega) continua a ser o "voltar" do sistema, o que é aceitável |
| 5 | Vídeo sem autoplay | PASS | Ao abrir aparece o poster + ▶ grande, sem reprodução (v3-04); um toque inicia ("Pausa", 0:04/0:06) |
| 6 | BUG-5 snackbar | PASS | Restaurar vídeo da Reciclagem → "1 vídeo restaurado" |
| 7 | Smoke R8 | PASS | Visualizador, Info (Duração), folha de partilha (Gmail, Mais opções), editor Texto/Ajustar/Emoji + Guardar, exportação do corte (Transformer), pesquisa "Viagens" → 5, Favoritos (tile 2 itens), Apresentação (ao parar fica na foto atual, por isso o BUG-6 também está corrigido), ACTION_VIEW content:// → ExternalViewerActivity, ACTION_PICK → PickerActivity. `logcat -b crash` vazio, sem FATAL / AndroidRuntime E |

Sem crashes no build release. Estado: emulador a correr; ficaram mais 1 vídeo `_cortado_` e 1 cópia `_editado_` no SD, e 2 fotos nos Favoritos (Screenshot_20261216_221000_ren, IMG_20261215_093000).
