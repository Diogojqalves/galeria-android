# Galeria — relatório de teste no emulador

- Data: 2026-12-17
- Dispositivo: AVD `moto_g77` (emulator-5554), Android 14 / API 34, 1272x2772 @ 440 dpi, cartão SD virtual `0000-0000` ("SDCARD"), locale do sistema en-US, GPU swiftshader
- APK: `Galeria/app/build/outputs/apk/debug/app-debug.apk` (debug)
- Screenshots: `tests/screenshots/NN-nome.png`
- Método: `adb shell input` (tap/swipe/text/keyevent), `uiautomator dump` para obter coordenadas, `content query` para confirmar o estado do MediaStore, Python/PIL para comparar o EXIF.

## Build e testes unitários

`./gradlew testDebugUnitTest assembleDebug --no-daemon -Pkotlin.incremental=false` → **BUILD SUCCESSFUL**.
Testes unitários: **32/32 passaram** (MediaLogicTest 6, EditorGeometryTest 25, SanityTest 1). 0 falhas, 0 erros, 0 ignorados.

## Resultados

| Fluxo | Resultado | Evidência |
|---|---|---|
| Permissões (primeira execução) | PASS | 05 ecrã de boas-vindas "Permitir acesso" → 06 diálogo do sistema → "Allow all" → 20 imagens. Com só acesso parcial: 02 faixa "Acesso limitado… Gerir" → 03 → 04 |
| A. Separador Imagens | PASS (com notas) | 01, 07, 08: agrupado por dia, cabeçalhos pt-PT ("Ontem", "15 de dezembro de 2026"), miniaturas OK, distintivo SD nas fotos do SD. Fast scroll só aparece com mais de 60 entradas: testado com 40 fotos extra (83/84), funciona mas o balão da data está partido (BUG-4) |
| B. Filtros | PASS | Memória interna = 14 (11), Cartão SD = 6 (12), Todos = 20; Este ano = 15, Últimos 30 dias = 7 (14), Mês (Agosto 2026) = 3 (15/16), Intervalo 10–15 dez = 4 (19/20), combinado SD+Agosto = 0 com estado vazio + "Limpar filtros" (17); o X dos chips limpa o filtro (18) |
| C. Álbuns | PASS (com notas) | 22/23: Câmara (SD, 6, com distintivo), Câmara (interno, 6), Capturas de ecrã 3, Viagens 5, tile Reciclagem (0 itens); abrir o álbum SD → "6 itens · Cartão SD" (24) |
| D. Criar álbum / copiar / mover | PASS (com bug) | "Teste" (interno) → seletor → 2 fotos → Copiar → "2 fotos copiadas" (29). "TesteSD" no SD → álbum pendente "0 itens" (32/33) → Mover 1 foto do SD → diálogo do sistema "modify" → Allow → `relative_path=Pictures/TesteSD/` no volume 0000-0000 (35). Mover entre volumes (interno→SD) = cópia + o original vai para a Reciclagem (36/37). **As cópias perdem DATE_TAKEN (BUG-1)** |
| E. Visualizador | PASS | 38: swipe para a próxima/anterior OK, duplo toque faz zoom (39), Info com nome/data/tamanho/resolução/tipo/caminho/armazenamento (41), Partilhar abre o ChooserActivity (42), back volta ao visualizador |
| F. Reciclagem | PASS | Eliminar a partir do visualizador (interna, 43/44) e da seleção (SD, 45–47) → diálogo do sistema "move to trash" → desaparecem da grelha; Reciclagem mostra "30 dias restantes", aviso de 30 dias, distintivo SD (48); visualizador do lixo com Restaurar / Eliminar permanentemente / Info (49); Restaurar → volta à grelha (51, MediaStore `is_trashed` limpo); Eliminar permanentemente → linha e ficheiro `.trashed-*` removidos (53); Esvaziar → confirmação "1 item será eliminado permanentemente" → diálogo do sistema → "A Reciclagem está vazia" (54/55) |
| G. Editor | PASS (com bug) | Recortar 1:1 + aplicar (57–59); Desenhar com vermelho e depois azul (61); Borracha apaga só os traços (62); Rodar 90° à direita + Endireitar 10,5° (63/64); Guardar → visualizador mostra `IMG_20261210_183000_editado_20261217_113844.jpg` na mesma pasta DCIM/Camera (66). EXIF: DateTime/DateTimeOriginal/Make/Model/ISO/FNumber/FocalLength copiados, Orientation=1, dimensões novas, Software=Galeria. Foto com EXIF Orientation=6 mostrada e guardada com a orientação correta (68–70). Foto do SD editada guardada no volume `0000-0000` DCIM/Camera (71). X com alterações → "Descartar alterações?" com Continuar a editar / Descartar (72). **GPS fica a zeros (BUG-2)**; DATE_TAKEN no MediaStore NULL (BUG-1) |
| H. Definições e modo escuro | PASS | Definições (73): Gestão de multimédia, armazenamento (Memória interna / Cartão SD SDCARD), Versão 1.0. Modo escuro: definições (74), grelha (75), álbuns (76), visualizador (77), editor (78), sem problemas de contraste |
| I. Rotação | PASS (com notas de UX) | Grelha em paisagem mantém o filtro SD e a posição (79); editor em paisagem mantém o recorte 3:4, o traço amarelo e a cor escolhida (80→81→82). Sem crash. Problemas de layout em paisagem (UX-1, UX-2) |
| J. Desempenho | INCONCLUSIVO | gfxinfo depois de 12 flings: 272 frames, 80,5% janky, p50 69 ms, p90 89 ms. Não é representativo (GPU por software swiftshader + build debug; "Slow issue draw commands" = 219). Memória com o editor aberto (foto 1200x1600): PSS total 200 MB (Native Heap 100 MB, Java 21 MB); na grelha 186 MB. Sem fugas óbvias (ViewRootImpl volta a 2) |
| Pinch (n.º de colunas) | NÃO TESTÁVEL | `adb input` não faz multitoque e não há outra forma na interface de mudar o n.º de colunas (nem menu, nem Definições) |

Não houve crashes: `logcat -b crash` vazio em todos os fluxos, sem FATAL / AndroidRuntime E para com.galeria.app.

## Bugs (por gravidade)

### BUG-2 (Alta) — O editor apaga a localização GPS do EXIF (fica 0°,0°,0° com referência vazia)
- Passos: pôr no dispositivo uma foto com GPS (teste: `DCIM/Camera/IMG_20261111_101010.jpg` e `SD DCIM/Camera/IMG_20261112_121212.jpg`, GPS 38°42'30"N 9°8'20"W) → abrir → Editar → qualquer alteração → Guardar → `adb pull` da cópia → ler o EXIF.
- Esperado: GPSLatitude/Longitude e respetivas referências iguais às do original.
- Real: `GPSLatitude (0,0,0)`, `GPSLatitudeRef ''`, `GPSLongitude (0,0,0)`, `GPSLongitudeRef ''`. Ficam escritas coordenadas falsas ("Null Island"), o que é pior do que não ter GPS.
- Causa provável: a app não declara/pede `ACCESS_MEDIA_LOCATION` e não usa `MediaStore.setRequireOriginal(uri)` antes de `openInputStream` em `BitmapUtils.copyExif`. O MediaProvider entrega um stream com a localização apagada. Correção: pedir `ACCESS_MEDIA_LOCATION` e abrir o original com `setRequireOriginal`. Se não houver permissão, saltar as tags GPS em vez de copiar valores vazios/zero.
- Screenshots: 70, 71. Dump EXIF no relatório final.

### BUG-1 (Média) — Cópias (Copiar para álbum, Mover entre volumes, cópia editada) ficam com DATE_TAKEN = NULL e aparecem em "Hoje"
- Passos: Álbuns → + → "Teste" → escolher `IMG_20261215_093000.jpg` → Copiar → `content query … --projection _display_name:relative_path:datetaken`.
- Esperado: a cópia mantém a data da original (15 dez 2026 09:30) e fica no mesmo grupo de data.
- Real: `datetaken=NULL` (o original tem `1797327000000`). A cópia é agrupada em "Hoje" (75: o grupo "Hoje" tem 6 cópias/edições), e o visualizador e a Info mostram "17 de dezembro de 2026 11:38" nas cópias editadas, apesar de o EXIF DateTimeOriginal ter sido copiado. O ficheiro copiado é idêntico byte a byte (mesmo md5).
- Causa provável: `MediaRepository.copy()` põe DATE_TAKEN no `insert` com IS_PENDING=1, mas o MediaProvider volta a ler os metadados ao limpar IS_PENDING e fica NULL. Pôr `DATE_TAKEN` também no `update` que limpa IS_PENDING (ou num update a seguir). O mesmo vale para o save do editor (usar o DATE_TAKEN da original).

### BUG-4 (Baixa/Média) — O balão de data do fast scroll fica estreito e parte o texto letra a letra
- Passos: ter mais de 60 entradas na grelha (testei com 40 fotos extra) → arrastar o polegar do fast scroll no lado direito.
- Esperado: balão numa linha, "20 de julho de 2026".
- Real: texto partido verticalmente "20 / de / julh / o / de / 202 / 6" (84). O `Surface` com `.width(200.dp)` está dentro de um `BoxWithConstraints` com 56 dp de largura (`FastScroller`, PhotoGrid.kt), por isso a largura fica limitada a cerca de 56 dp. Usar `wrapContentWidth(unbounded = true)` / `requiredWidth`, ou desenhar o balão fora da pista de 56 dp.
- Também: com menos de 60 entradas não há scrollbar, o que está bem para uma galeria pequena.

### BUG-5 (Baixa) — Botão "Guardar" do editor sem texto para acessibilidade
- O `uiautomator dump` mostra o FAB Guardar (bounds [891,2530][1228,2684]) sem `text` nem `content-desc` (os outros botões do editor têm content-desc). O TalkBack não o anuncia. Adicionar contentDescription/semântica.

### BUG-6 (Baixa) — Precisão do ExposureTime reduzida na cópia
- Original 1/120 s (0.008333…) → cópia `0.0083` (o ExifInterface.getAttribute devolve um double arredondado e o setAttribute reescreve-o). Para tags racionais, copiar o valor racional bruto (ex.: `getAttributeRange`/bytes, ou converter para "1/120").

### BUG-7 (Baixa) — CloseGuard "A resource failed to call release"
- Um aviso `W System: A resource failed to call release.` às 11:45:13 (depois de sair do editor/grelha). Há um stream, cursor ou PFD que não é fechado algures. Ativar StrictMode `detectLeakedClosableObjects` em debug para encontrar onde.

### Observações (sem defeito funcional)
- O emulador está em en-US, por isso os componentes do sistema/Material (date range picker "December 2026", "Sunday", diálogos de consentimento) estão em inglês e o tamanho aparece "93.18 kB" (ponto) junto a "1,9 MP" (vírgula). No moto g77 real em pt-PT deve ficar consistente. Para forçar pt-PT nos pickers: `LocalConfiguration`/locale da app.
- `WindowOnBackDispatcher: OnBackInvokedCallback is not enabled` → adicionar `android:enableOnBackInvokedCallback="true"` (predictive back, Android 14+/16).

## UX / UI no ecrã do moto g77 (6,78", 1272x2772, 440 dpi)

- **UX-1 (Média) Grelha em paisagem**: mantém 4 colunas, por isso cada miniatura tem cerca de 690 px e só cabe uma linha. A barra inferior ocupa cerca de 25% da altura (79). Sugestão: mais colunas em paisagem (por ex. 7–8) e NavigationRail em vez da barra inferior.
- **UX-2 (Média) Editor em paisagem**: a paleta vertical de cores fica cortada (só branco/preto/meio vermelho visíveis; amarelo…roxo e o seletor de tonalidade não se alcançam) (81). A foto fica pequena por causa das barras.
- **UX-3** Dois álbuns chamados "Câmara" (interno e SD) só se distinguem pelo pequeno ícone SD na capa. Sugestão: subtítulo "Cartão SD" no tile ou nome "Câmara (SD)".
- **UX-4** Agrupar por dia com 1–2 fotos por dia deixa muito espaço vazio (o cabeçalho e uma miniatura por linha). A Samsung Gallery agrupa por dia mas permite mudar para mês com o pinch. Como o pinch não se consegue usar em todos os contextos (acessibilidade), oferecer também "Vista: dia/mês" ou o n.º de colunas no menu ⋮.
- **UX-5** Ao mudar um filtro, a grelha mantém a posição de scroll antiga (11: abre a meio da lista com o cabeçalho "Imagens n imagens" recolhido, por isso não se vê a contagem). Sugestão: voltar ao topo quando o filtro muda.
- **UX-6** Na Reciclagem, o distintivo SD sobrepõe-se ao texto "30 dias restantes" na miniatura (48).
- **UX-7** Ferramenta Rodar: o "0°" à direita do slider é um botão de repor mas parece um valor (mostra "0°" depois de rodar 90°). Usar ícone/"Repor".
- **UX-8** Os chips de rácio (Livre…9:16) cortam o 9:16 na margem direita (58). Funciona com scroll horizontal, mas reduzir o padding faz caber tudo em 1272 px.
- **UX-9** "Mover" para outro volume deixa o original na Reciclagem durante 30 dias (ocupa espaço no interno). Pode surpreender: indicar no snackbar ou eliminar o original definitivamente depois de confirmar.
- **UX-10** A Info não mostra câmara, exposição nem localização (a Samsung Gallery mostra). Opcional.
- **UX-11** As cores do pincel e o slider de espessura ficam por cima da foto na zona direita, tal como no WhatsApp. Funciona bem em retrato.
- Pontos positivos: o tamanho dos alvos de toque e os textos estão legíveis a 440 dpi; os ecrãs vazios ("Sem fotos para este filtro" + Limpar filtros, "Álbum vazio" + Adicionar fotos, "A Reciclagem está vazia") são claros; os diálogos de consentimento do sistema aparecem para mover/eliminar/restaurar (a definição "Gestão de multimédia" permite evitá-los); o modo escuro é consistente.

## Estado deixado no emulador
- Emulador a correr (emulator-5554), retrato, `accelerometer_rotation=0`, `user_rotation=0`, modo noturno desligado.
- Dados de teste adicionados: álbuns `Pictures/Teste` (2 cópias) e `SD Pictures/TesteSD` (2), 3 cópias `*_editado_*`, 2 fotos com EXIF rico (`DCIM/Camera/IMG_20261111_101010.jpg` com orientação 6 e GPS, `SD DCIM/Camera/IMG_20261112_121212.jpg` com GPS). Eliminados permanentemente durante o teste: `Screenshot_20261201_140500.jpg` (original interno) e `DCIM/Camera/IMG_20261215_101500.jpg` (original). A cópia em Teste continua lá. Para repor: apagar as pastas e voltar a correr `tools/seed-media.sh`.
