# Galeria: análise de lacunas de funcionalidades

Data: 2026-12-17. Comparação com Samsung Gallery (One UI 7/8), Google Photos (só funcionalidades locais) e Fossify/Simple Gallery.
O estado foi confirmado no código em `Galeria/app/src/main` e não só no PLAN.md. Fontes: páginas de ajuda da Samsung (ANS10002535, ANS10010350, "hide albums"), lista de funcionalidades do Fossify Gallery (GitHub/F-Droid), Android Authority "best Samsung Gallery features".

Legenda: ✅ existe · 🟡 parcial · ❌ falta · 📅 já planeado (PLAN 9/10). Prioridade (só nas lacunas): **P0** básico, o utilizador nota de imediato · **P1** esperado numa galeria ao estilo Samsung · **P2** extra.

## 1. Checklist

### Navegação / grelha
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Grelha por data (dia; mês nas 8 colunas) | ✅ | | PhotoGrid/MediaLogic |
| Pinch para mudar o n.º de colunas (persistido) | ✅ | | SettingsStore.gridColumns |
| Vista dia/mês sem pinch (menu) | ❌ | P2 | UX-4; acessibilidade |
| Fast scroll com balão de data | 🟡 | | BUG-4 (largura do balão) |
| Long-press + arrastar seleciona um intervalo; "Tudo"; selecionar um grupo pelo cabeçalho | ✅ | | |
| Opções de ordenação das fotos (data de captura/modificação, nome, tamanho, asc/desc) | ❌ | P1 | só DATE_TAKEN desc |
| Filtro de armazenamento (interno/SD) e de data | ✅ | | |
| Filtro de tipo (fotos/vídeos) | 📅 | | PLAN 9 |
| Mais colunas e NavigationRail em paisagem | ❌ | P1 | UX-1 |
| Atualização automática quando há fotos novas (ContentObserver) | ✅ | | |
| Bibliotecas grandes (10k+): lista completa em memória, sem paginação | 🟡 | P1 | testar com 10k |

### Visualizador
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Swipe entre fotos, pinch e duplo toque para zoom, toque para ecrã imersivo | ✅ | | ZoomableImage |
| **Arrastar para baixo para fechar** | ❌ | **P0** | |
| Botão **Favorito** (coração) | ❌ | **P0** | |
| Menu "⋮ Mais" no visualizador (copiar/mover para álbum, renomear, definir como, abrir com, apresentação) | ❌ | **P0** | hoje só há Info/Editar/Partilhar/Eliminar |
| **Definir como** (fundo / contacto) | ❌ | **P0** | |
| Abrir com outra app | ❌ | P1 | |
| Apresentação de diapositivos | ❌ | P1 | |
| Detalhes: nome/data/tamanho/resolução/caminho | ✅ | | |
| Detalhes: câmara/exposição/ISO + localização/mapa | ❌ | P1 | UX-10 |
| Editar data/hora e nome nos detalhes | ❌ | P2 | |
| Rodar rápido (90°) sem abrir o editor | ❌ | P2 | |
| Faixa de miniaturas por baixo | ❌ | P2 | |
| Reprodução de vídeo | 📅 | | PLAN 9 |
| GIF animado | ❌ | P1 | Coil sem `coil-gif`, por isso fica estático |
| Fotos em movimento (Motion Photo) | ❌ | P2 | |
| HEIC/HEIF/WebP/AVIF | ✅ | | descodificação nativa (ImageDecoder/Coil) |
| RAW/DNG | 🟡 | P2 | depende do descodificador do sistema |

### Organização
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Álbuns existentes, criar e eliminar álbum, álbum pendente | ✅ | | |
| Copiar/mover a partir da seleção | ✅ | | |
| **Favoritos** (álbum/entrada própria) | ❌ | **P0** | |
| **Renomear álbum** | ❌ | **P0** | |
| Renomear ficheiro | ❌ | P1 | |
| Ocultar álbuns (mostrar/ocultar) | ❌ | P1 | Samsung: "Ocultar ou mostrar álbuns" |
| Ordenar álbuns (personalizado/nome/n.º de itens/mais recente), arrastar para reordenar | ❌ | P1 | hoje: ranking fixo + nome |
| Distinguir álbuns com o mesmo nome (interno/SD) | 🟡 | P1 | UX-3, só um ícone pequeno |
| Escolher a capa do álbum | ❌ | P2 | |
| Agrupar álbuns / vista em lista | ❌ | P2 | |
| Álbum "Recentes" / "Vídeos" / "Capturas de ecrã" automáticos | 🟡 | P2 | as capturas de ecrã já aparecem como bucket |
| Pasta segura/privada (PIN/biometria) | ❌ | P2 | |
| Desfazer no snackbar depois de eliminar | ❌ | P2 | já existe a Reciclagem |

### Pesquisa
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Pesquisa por nome de ficheiro/álbum/data ("dezembro 2025") | ❌ | P1 | |
| Pesquisa por local (geocodificação inversa) | ❌ | P2 | |
| Pesquisa por conteúdo/pessoas (ML) | ❌ | P2 | fora de âmbito |

### Editor de fotos
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Recortar com rácios, rodar 90°, endireitar, espelhar | ✅ | | |
| Desenhar (cores, espessura, desfazer) + borracha | ✅ | | |
| Guardar como cópia + EXIF | ✅🟡 | | BUG-2 e BUG-1 na fase 4b |
| Texto e emoji (estilo WhatsApp) | ❌ | P1 | o pedido era "como no WhatsApp" |
| Ajustes (brilho, contraste, saturação, temperatura) | ❌ | P1 | básico no editor da Samsung |
| Filtros predefinidos | ❌ | P2 | |
| Desfocar/mosaico, autocolantes, redimensionar | ❌ | P2 | |
| Repor original | ✅ | | não destrutivo: o original fica intacto |
| Recebe ACTION_EDIT de outras apps | ❌ | P1 | ver integração |

### Vídeo
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Reproduzir + cortar | 📅 | | PLAN 9 / 5b |
| Retirar o som, extrair fotograma, velocidade, rodar | ❌ | P2 | |

### Partilha e privacidade
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Partilhar 1 ou vários (chooser do sistema) | ✅ | | MediaActions.share |
| Folha de partilha própria (Gmail/Outlook/WhatsApp/Slack) | 📅 | | PLAN 10 |
| Partilha de tipos mistos foto+vídeo (`*/*` ou `image/*`+`video/*`) | 🟡 | P1 | hoje cai para `image/*`; ver no 5a |
| Remover a localização ao partilhar | ❌ | P1 | opção da Samsung e do Fossify |
| Redimensionar antes de partilhar | ❌ | P2 | |
| Copiar para a área de transferência | ❌ | P2 | |

### Integração com o sistema (manifesto)
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| **Abrir foto/vídeo de outras apps (ACTION_VIEW)**: gestor de ficheiros, notificação da câmara, Chrome | ❌ | **P0** | o manifesto só tem MAIN/LAUNCHER |
| Escolher fotos para outras apps (ACTION_PICK / GET_CONTENT) | ❌ | P1 | |
| ACTION_EDIT ("Editar com Galeria") | ❌ | P1 | |
| Câmara a partir da galeria | ❌ | P2 | |
| Imprimir (PrintHelper) | ❌ | P2 | |
| Widget (foto do dia / álbum) | ❌ | P2 | |
| Atalho de app para a Reciclagem/Favoritos | ❌ | P2 | |

### Reciclagem, armazenamento, limpeza
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Reciclagem de 30 dias, restaurar, eliminar, esvaziar | ✅ | | |
| Cartão SD: filtro, distintivo, definições | ✅ | | |
| Uso de armazenamento por volume/álbum | ❌ | P2 | |
| Duplicados/limpeza | ❌ | P2 | |

### Definições, acessibilidade, idioma, plataforma
| Funcionalidade | Estado | Prio | Nota |
|---|---|---|---|
| Tema do sistema + cores dinâmicas | ✅ | | Theme.kt |
| Escolher o tema (claro/escuro/sistema), separador inicial, vista predefinida | ❌ | P2 | |
| Acessibilidade (content-desc, alvos de 48 dp) | 🟡 | | BUG-5 na fase 4b |
| Textos em `strings.xml` (pt-PT + en) | ❌ | P2 | todo o texto está fixo no Kotlin; `strings.xml` só tem app_name |
| Paisagem (editor) | 🟡 | | UX-2 na fase 4b |
| targetSdk 34 num dispositivo Android 16 (edge-to-edge, 16 KB pages) | 🟡 | P2 | subir para 35/36 quando o build permitir |

## 2. P0: fazer já

| # | Funcionalidade | Porquê | Implementação (Android 11–16) | Área |
|---|---|---|---|---|
| P0-1 | **Favoritos** (coração no visualizador e na seleção, entrada "Favoritos" nos Álbuns) | Está em todas as galerias, e o coração é o primeiro botão que se procura | `MediaStore.createFavoriteRequest(resolver, uris, true/false)` → IntentSender (sem diálogo com MANAGE_MEDIA). Ler `MediaColumns.IS_FAVORITE` na projeção; álbum virtual = filtro `IS_FAVORITE=1`. Partilha o estado com a Google Photos/Files | data (Models.isFavorite, repository request), viewer, seleção, albums (tile especial) |
| P0-2 | **Abrir de outras apps (ACTION_VIEW)** | Tocar numa foto no gestor de ficheiros, no Chrome ou noutra app e ver "Abrir com Galeria" é básico; sem isto a app não pode ser a galeria predefinida | `<intent-filter>` VIEW + DEFAULT + BROWSABLE, `mimeType image/*` e `video/*` (scheme content/file). No MainActivity tratar `intent.data` (onCreate + onNewIntent): se for um URI do MediaStore, abrir o visualizador nessa foto dentro do álbum; se for um URI externo (FileProvider), usar um visualizador simples só desse URI (partilhar/editar como cópia). Opcional: `REVIEW` da câmara (`android.provider.action.REVIEW`) | manifesto, MainActivity, navegação, viewer |
| P0-3 | **Arrastar para baixo para fechar o visualizador** | Gesto universal (Samsung, Google Photos, WhatsApp); hoje só há a seta/back | No ZoomableImage, quando a escala é 1 e o arrasto é sobretudo vertical: `detectVerticalDragGestures` / `draggable(Vertical)` → translationY + alfa do fundo; acima de cerca de 25% da altura ou fling, `navigator.back()`, senão volta com spring. Não pode entrar em conflito com o pager horizontal nem com o zoom | viewer (ZoomableImage/ViewerScreen) |
| P0-4 | **Renomear álbum** | Gestão básica de álbuns, ao lado de criar/eliminar | Para todos os itens do bucket: `createWriteRequest(uris)` → depois `update(RELATIVE_PATH = "<pai>/<novoNome>/")` em lote (o mesmo mecanismo do applyMove). Validar o nome e evitar colisões; não deixar renomear DCIM/Camera nem Screenshots. Atualizar os álbuns pendentes no SettingsStore | data (repository), albums (AlbumDetail menu + diálogo) |
| P0-5 | **Definir como (fundo / contacto)** | Opção de menu padrão na Samsung ("Definir como imagem de fundo") | `Intent(Intent.ACTION_ATTACH_DATA).setDataAndType(uri, mime).putExtra("mimeType", mime).addFlags(GRANT_READ_URI_PERMISSION)` + `createChooser`. Mostra o recorte de fundo do launcher, os contactos e o WhatsApp. Não é preciso WallpaperManager nem a permissão SET_WALLPAPER | viewer (menu ⋮) |
| P0-6 | **Menu "⋮" no visualizador**: copiar/mover para álbum, definir como, abrir com, apresentação, renomear | Hoje não há forma de mover ou copiar a foto que se está a ver, o que força a voltar à grelha e selecionar | Reutilizar o fluxo PendingOp do SelectionController com `listOf(current)`. É o contentor para P0-5, P1-1, P1-2 e P1-5 | viewer |

## 3. P1: esperado numa galeria ao estilo Samsung

| # | Funcionalidade | Porquê | Implementação | Área |
|---|---|---|---|---|
| P1-1 | Apresentação de diapositivos | Está no menu ⋮ da Samsung, para álbum ou seleção | Rota `slideshow/{source}`: pager com `animateScrollToPage` num ciclo a cada 3 s (crossfade), ecrã imersivo + `FLAG_KEEP_SCREEN_ON`; toque para parar | viewer |
| P1-2 | Abrir com outra app | Útil para editores externos (Snapseed, Lightroom) | `ACTION_VIEW` com o URI + GRANT_READ, num `createChooser` | viewer |
| P1-3 | Escolher fotos para outras apps (ACTION_PICK / GET_CONTENT) | A Samsung aparece no "Escolher com" de apps antigas e de formulários web. As apps modernas usam o Photo Picker do sistema, por isso fica em P1 e não em P0 | Activity com intent-filters PICK (`vnd.android.cursor.dir/image`, `image/*`, `video/*`) e GET_CONTENT (`CATEGORY_OPENABLE`). Grelha em modo de seleção (EXTRA_ALLOW_MULTIPLE → ClipData) → `setResult(RESULT_OK, Intent().setData(uri).addFlags(GRANT_READ))` | manifesto, nova PickerActivity que reutiliza o PhotoGrid |
| P1-4 | ACTION_EDIT ("Editar com Galeria") | Outras apps (Files, Google Photos) pedem um editor | intent-filter EDIT `image/*` → PhotoEditorScreen com o URI recebido; guardar a cópia em Pictures/Galeria quando o URI não for do MediaStore | manifesto, editor (saveCopy fallback) |
| P1-5 | Renomear ficheiro | A Samsung tem "Mudar nome" nos detalhes | `createWriteRequest` + `update(DISPLAY_NAME)`, mantendo a extensão | data, viewer |
| P1-6 | Ordenação das fotos e dos álbuns | A Samsung tem "Ordenar por" nas duas vistas | Fotos: DATE_TAKEN / DATE_MODIFIED / DISPLAY_NAME / SIZE com asc/desc em `QUERY_ARG_SORT_COLUMNS`; sem data → sem cabeçalhos. Álbuns: personalizado (ordem guardada no DataStore, arrastar para reordenar), nome, n.º de itens, mais recente | data (query + SettingsStore), MediaLogic albumComparator, UI menu |
| P1-7 | Ocultar álbuns | Muito usado para esconder pastas do WhatsApp, Telegram e Downloads | Lista de bucket ids ocultos no DataStore, filtrada nas vistas Imagens/Álbuns; ecrã "Ocultar ou mostrar álbuns" com interruptores. Não usar `.nomedia`, que esconderia o álbum de todas as apps | data (SettingsStore, MediaLogic), albums, settings |
| P1-8 | Pesquisa | O ícone 🔍 está na barra da Samsung e da Google Photos | Barra de pesquisa local sobre a lista em memória: nome do ficheiro, nome do álbum, mês/ano em pt-PT ("agosto 2026"), "vídeo", "captura". Sem ML | ui (nova SearchScreen), MediaLogic |
| P1-9 | Detalhes: câmara, exposição, ISO, distância focal, localização + mapa | A Samsung mostra-os; UX-10 | ExifInterface com `setRequireOriginal` (ACCESS_MEDIA_LOCATION já declarada): TAG_MAKE/MODEL/F_NUMBER/EXPOSURE_TIME/ISO/FOCAL_LENGTH, `latLong`. Mapa: botão que abre `geo:lat,lng?q=lat,lng` (sem SDK de mapas); morada via `Geocoder.getFromLocation` (API 33+ assíncrona) | viewer (InfoSheet) |
| P1-10 | Remover a localização ao partilhar | Privacidade; está na partilha da Samsung e do Fossify | Interruptor na folha de partilha (📅 PLAN 10): copiar para `cacheDir`, limpar as tags GPS com ExifInterface e partilhar via FileProvider | share sheet, FileProvider no manifesto |
| P1-11 | GIF animado | GIFs guardados de browsers e de chats parecem partidos | `io.coil-kt:coil-gif` + `ImageDecoderDecoder.Factory()` no ImageLoader (API 28+), só no visualizador | data (ImageLoader), build.gradle |
| P1-12 | Editor: texto e emoji | O pedido era "como no WhatsApp", e o editor do WhatsApp tem T e 😊 | Camada de objetos (texto/emoji) com transformação (mover, pinch, rodar), cor e fundo; desenhada em `drawScene`/render antes de guardar | editor |
| P1-13 | Editor: ajustes de brilho, contraste e saturação | Básico em qualquer editor de galeria | `ColorMatrix` (concat brilho/contraste/saturação) no Paint do bitmap em drawScene; sliders; aplicado no render final | editor (BitmapUtils.drawScene, novo AdjustTool) |
| P1-14 | Paisagem: mais colunas + NavigationRail | UX-1: com o telefone deitado só se vê uma linha | `WindowSizeClass` / `LocalConfiguration.orientation`: colunas × 1,75 em paisagem; NavigationRail em vez da NavigationBar | ui (MainScreen, PhotoGrid) |
| P1-15 | Distinguir álbuns duplicados (interno/SD) | UX-3: dois "Câmara" confundem | Subtítulo "Cartão SD · 6" no tile | albums |
| P1-16 | Desempenho com mais de 10k itens | É comum haver 10–30k fotos; a lista completa e a re-query a cada alteração podem bloquear | Testar com 10k imagens sintéticas no AVD. Se for lento: projeção mínima, debounce do observer (já em revisão), diff incremental ou Paging 3 | data, testes |
| P1-17 | Partilha mista foto+vídeo | A partilha múltipla com vídeos usa hoje `image/*` | Tipo `*/*` (ou o mais comum) quando os MIME são mistos; garantir no 5a | MediaActions / share sheet |

## 4. P2 (27 itens)
Vista dia/mês por menu, rotação rápida no visualizador, faixa de miniaturas, Motion Photo, RAW completo, editar data/hora, escolher a capa do álbum, agrupar álbuns/vista em lista, álbuns automáticos (Recentes/Vídeos), pasta segura, desfazer no snackbar, pesquisa por local, pesquisa por ML, filtros predefinidos, desfocar/mosaico/autocolantes/redimensionar, extras de vídeo (som/fotograma/velocidade), redimensionar antes de partilhar, copiar para a área de transferência, abrir a câmara, imprimir, widget, atalhos da app, uso de armazenamento, duplicados, definições de tema e separador inicial, strings.xml/i18n, targetSdk 35/36.

## 5. Já tratado ou planeado (não repetir)
Vídeos com reprodução e corte (📅 9), folha de partilha própria (📅 10), BUG-1/2/4/5 e UX-2 (fases 4a/4b em curso).
