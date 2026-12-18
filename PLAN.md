# Galeria — plano do projeto

App de galeria Android (estilo Samsung Gallery) para Motorola moto g77 / Android.

## Stack
- Kotlin 2.0.20 + Jetpack Compose (BOM 2024.09.x) + Material 3
- Gradle 8.9 (wrapper), AGP 8.5.2, JDK 21 (`C:\Program Files\Microsoft\jdk-21.0.10.7-hotspot`)
- compileSdk 34, targetSdk 34, minSdk 30
- Android SDK: `%LOCALAPPDATA%\Android\Sdk` (platforms 33/34, build-tools 34.0.0)
- Package: `com.galeria.app`, nome da app: "Galeria"
- Imagens: Coil 2.x (coil-compose). Navegação: navigation-compose.
- Projeto em `c:\Users\diogo\Desktop\motorola\Galeria`

## Funcionalidades
1. Grelha de fotos (vista "Imagens") agrupada por data, pinch para mudar nº de colunas
2. Álbuns existentes (MediaStore BUCKET_ID/BUCKET_DISPLAY_NAME), abrir álbum
3. Criar álbum (pasta em Pictures/<nome> via RELATIVE_PATH; mover/copiar fotos para lá)
4. Filtros: armazenamento (Memória interna / Cartão microSD / Todos, via MediaStore volumes) e data (intervalo / ano / mês)
5. Visualizador em ecrã inteiro (swipe, zoom, partilhar, apagar, info, editar)
6. Editor: recortar (com rácios, rodar) e desenhar (estilo WhatsApp: cores, espessura, desfazer), guardar como cópia
   - Pedido extra: **borracha** (apaga traços desenhados, não a foto), **copiar EXIF** da original para a cópia (exceto orientação/dimensões/miniatura), **rodar** como ferramenta própria (90° esq/dir + endireitar ±45°)
8. **Reciclagem**: apagar → vai para a Reciclagem (MediaStore `createTrashRequest`, IS_TRASHED). Durante 30 dias as fotos são visíveis na Reciclagem (separador/entrada própria, com "faltam X dias" via DATE_EXPIRES), podem ser restauradas (`createTrashRequest(..., false)`) ou eliminadas permanentemente (`createDeleteRequest`), e "Esvaziar reciclagem". Após 30 dias o sistema elimina-as automaticamente. Query de itens no lixo com `QUERY_ARG_MATCH_TRASHED = MATCH_ONLY`. → **minSdk passa a 30** (Android 11+, necessário para a API de lixo; o dispositivo alvo tem Android 16).
9. **Vídeos** (pedido extra): mostrar vídeos na grelha/álbuns/filtros/reciclagem (MediaStore.Video, READ_MEDIA_VIDEO), ícone ▶ + duração na miniatura, filtro de tipo (Todos/Fotos/Vídeos); visualizador com leitor (Media3 ExoPlayer: play/pause, barra de progresso, som); **cortar vídeo** (escolher início/fim numa timeline com miniaturas, pré-visualizar, guardar como cópia MP4 via Media3 Transformer, mesma pasta/volume, mantém data).
10. **Partilhar** fotos e vídeos (1 ou vários): folha de partilha própria com as apps instaladas que aceitam o tipo (queryIntentActivities + `<queries>` no manifesto), destacando Gmail, Outlook, Email, WhatsApp, Slack quando instaladas, + "Mais opções" (chooser do sistema). ACTION_SEND / ACTION_SEND_MULTIPLE com FLAG_GRANT_READ_URI_PERMISSION e ClipData.
7. Permissões Android 13/14 (READ_MEDIA_IMAGES + acesso parcial)
11. **Atualização em tempo real** (pedido extra): reagir em <1 s a alterações externas (apagar via WhatsApp/gestor de ficheiros, downloads, novas fotos, cartão SD) — ContentObserver em todos os volumes com tipo de alteração, verificação barata com `MediaStore.getGeneration` ao voltar à app, diffs estáveis (sem perder scroll), cache de miniaturas com DATE_MODIFIED, visualizador/editor robustos a ficheiros apagados. QA final testa apagando/adicionando ficheiros via adb com a app aberta.

## Dispositivo (confirmado pelo utilizador)
- moto g77 (2026), 6.78" AMOLED 120 Hz, Android 16, **tem ranhura microSD (confirmado)** — filtro "Cartão SD" é funcionalidade de primeira classe (continua a ser detetado em runtime; mostrar estado "sem cartão inserido" em vez de esconder).

## Fases (orquestração com sub-agentes)
| Fase | Agente | Estado |
|---|---|---|
| 1a | Investigação (device specs, MediaStore, SD card, permissões) → `docs/research.md` | ✅ |
| 1b | Scaffold do projeto + build debug de validação do toolchain | ✅ |
| 2a | Feature: dados + grelha + álbuns + filtros + visualizador + reciclagem | ✅ build OK, 6 testes OK (usar `-Pkotlin.incremental=false`) |
| 2b | Feature: editor (recortar + desenhar) em `com.galeria.app.editor` | ✅ v2: borracha, EXIF, rodar/endireitar + correções da revisão; 25 testes OK |
| 3a-ed | Revisão do editor | ✅ sem crashes; 3 major (back durante guardar, crop cancelado aplicado, memória) |
| 2c | Ambiente de teste: emulador "moto_g77" (cmdline-tools, system image, AVD c/ cartão SD, fotos de exemplo, scripts em `tools/`) | ✅ emulator-5554, API 34, SD = volume `0000-0000`, 20 fotos (14 internas, 6 SD) |
| 3a | Revisão de código (resto da app) | ✅ sem críticos; 4 major (ops canceladas na rotação, move entre volumes ignora lixo, re-query sem debounce, expiração 30 dias não garantida) + 8 minor |
| 3c | Teste no emulador (instalar APK, percorrer fluxos, screenshots) | ✅ 32/32 testes, 0 crashes; bugs: GPS 0,0 no EXIF, data perdida em cópias, bolha fast-scroll, landscape → `tests/emulator-test-report.md` |
| 4a | Correções gerais (revisão + teste) — agente A | ✅ 39 testes OK; assinatura release configurada (keystore em `Galeria/keystore/`) |
| 4b | Correções editor (GPS/EXIF, data, acessibilidade, landscape) — agente B | ✅ 31 testes OK (falta validar no emulador) |
| 3b | Testes (unit tests + build + lint) | ⬜ |
| 5a | Vídeos (dados, grelha, leitor, reciclagem) + folha de partilha + GIF + desempenho + tempo real — agente A | ✅ |
| 5b | Cortar vídeo (`com.galeria.app.video`, Media3 Transformer) — agente C | ✅ 9 testes OK (isolado); falta build completo |
| 5c | Funcionalidades da auditoria (`docs/feature-gap-analysis.md`) — aprovadas: **todos os P0** + P1 visualizador/integração, organização/pesquisa, editor (texto/emoji, ajustes), remover localização ao partilhar, otimização de desempenho (sem teste de 10k fotos) | D ✅ (75 testes OK, build OK) · B ✅ (45 testes do editor OK) |
| 5d | Ícone adaptativo (com camada monocromática) | ✅ previews em `docs/icon/`, scripts em `tools/icon/` |
| 6 | Revisão final + teste no emulador v2 (build completo: 75/75 testes OK) | ✅ revisão: 4 major; QA: 10/12 PASS, 0 crashes, emoji invisível, data do vídeo cortado, gesto voltar na timeline |
| 7 | Correções finais (A, B, C, D em paralelo) + **APK release final assinado** | ✅ 77/77 testes, `Galeria-release.apk` (5,8 MB, CN=Galeria) arranca no emulador · ✅ verificação release: 7/7 PASS, 0 crashes |

## Contrato entre features
- Editor expõe: `@Composable fun PhotoEditorScreen(imageUri: Uri, onClose: (savedUri: Uri?) -> Unit)` em `com.galeria.app.editor`
- Rota de navegação: `editor/{encodedUri}`
