# iForge planı

Pipeline dosyalarını (GitHub Actions, GitLab CI, Bitbucket, Azure DevOps) IntelliJ içinde yönetmek: Code | Preview
editörü (node tabanlı akış), sağlayıcının linter'ı, AI paneliyle agentic düzenleme (Auto / Manual) ve lint hatalarını
limitli bir döngüyle AI'a düzelttirme. **Öncelik: GitHub Actions + Ollama local.** Diğerleri ilk sürüm beğenilirse.

## Ürün ve parçalar (karar 2026-12-15)
Ad **iForge**. Taslaklar onaylandı (`.claude/screens/pipeline/0[1-5]-*.png`). Aynı aracın iki yüzü:

| Parça | Yer | Teknoloji | İçerik |
|---|---|---|---|
| `forge-hammer` | `iflow/iflow-elements/forge-hammer` (`@iflow/forge-hammer`) | React 19 + `@xyflow/react` + dagre, Tailwind v4, core/glyph | Node editörü: YAML -> graph (TS, `yaml` paketiyle satır konumları), Preview + diff modu. `elements-graph` yalnız ağaç destekliyor (tek üst); pipeline DAG olduğu için onun üstüne değil, aynı bağımlılıklarla ayrı paket. |
| `iforge-core` | yeni repo `iforge/` içinde Gradle modülü | Saf Kotlin/JVM, IntelliJ/Spring bağımlılığı yok | Linter çalıştırıcı (actionlint), `PipelineAgent`'lar, `FixLoop`, prompt'lar. Plugin ve backend ortak kullanır (mavenLocal / composite build). |
| `less-iforge-plugin` | bu monorepo | Kotlin IntelliJ plugin'i | Code / Preview editörü (Preview = JCEF'te `forge-hammer`'ın tek dosyalık bundle'ı), annotator, `iForge AI` tool window. |
| `iforge-standalone` | yeni repo `iforge/` | Spring Boot 4 BE (Java, global Spring kuralları geçerli) + TanStack Start FE (`@iflow/elements` + `forge-hammer`) | Web sürümü. |

Graph JS tarafında kurulduğu için Kotlin'de graph modeli yok; plugin JCEF'e yalnız YAML metni + lint sonuçlarını verir.
Aşağıdaki 2. ve 3. bölümdeki graph/preview ayrıntıları `forge-hammer`'a aittir.

### Ajan stili
Model tool-calling destekliyorsa (Ollama `/api/tags` -> `capabilities` içinde `tools`; Claude/Codex/Gemini her zaman)
araçlarla düzenler: `read_workflow`, `replace_range`/`set_yaml`, `lint`. Plugin araç çağrılarını uygulamadan önce
biriktirir; sonuç yine "önerilen yeni YAML"dır, böylece Auto/Manual ve diff iki yolda aynı kalır. Desteklemiyorsa
(ör. `gemma3:12b`) model tam YAML'ı döndürür.

## Makinede bulunanlar (2026-12-15)
- Ollama `localhost:11434` çalışıyor: `gemma3:12b` (tools yeteneği YOK), `qwen2.5:1.5b` (tools var, çok küçük).
  Sonuç: ajan, model tool-calling'e dayanmamalı. Model tüm YAML'ı geri döndürür, plugin uygular.
- `claude`, `codex` var; `gemini` ve `actionlint` yok (`brew install actionlint`).

## Mimari

### 1. Sağlayıcı soyutlaması (`provider/`)
`PipelineProvider`: dosyayı tanır, YAML'ı `PipelineGraph`'a çevirir, linter'ı çalıştırır.
- `GitHubActionsProvider`: `.github/workflows/*.y(a)ml`. İlk ve tek uygulanan.
- Sonra: GitLab (`.gitlab-ci.yml`), Bitbucket (`bitbucket-pipelines.yml`), Azure (`azure-pipelines.yml`).

Plugin'de dosya tanıma Kotlin'de (yol deseni), YAML -> graph `forge-hammer`'da (TS `yaml` paketi, satır konumları
node'dan koda gitmek için).

### 2. Graph modeli (`graph/`)
Node türleri: `Trigger` (on: push/pull_request/workflow_dispatch + inputs), `Job` (runs-on, needs, if, matrix,
outputs), `Step` (uses / run, with, env, id, outputs), `Input`, `Output`, `Secret/Env` referansları.
Kenarlar:
- akış: `needs` (job -> job), job içinde step sırası;
- veri: `${{ needs.<job>.outputs.<x> }}`, `${{ steps.<id>.outputs.<x> }}`, `${{ inputs.<x> }}`, `${{ secrets.X }}`
  ifadelerinden regex ile çıkarılır (kesik çizgi).

### 3. Editör: Code | Preview (`editor/`)
`less-middle-plugin`'deki `HtmlPreviewEditorProvider` deseni: `TextEditorWithPreviewProvider` + JCEF. Workflow
dosyası açılınca üstte Code / Split / Preview anahtarı (IntelliJ'in standart split editör araç çubuğu).
- Code: standart YAML editörü (vurgulama, IntelliJ'in GitHub workflow JSON şeması, actionlint işaretleri).
- Preview: JCEF sayfası (`resources/pipeline-preview/index.html`, kütüphanesiz SVG). Graph JSON `window.onGraph(json)`
  ile verilir, metin değişince 300 ms debounce ile yenilenir. Yerleşim: `needs` derinliğine göre sütunlar
  (trigger -> job katmanları), job kartının içinde step listesi, input/output portları, veri kenarları kesik.
  Node'a tıklama -> koddaki satıra gider. Lint hatası olan node kırmızı kenarlı + hata rozeti.
- Manual modda önerilen değişiklik burada diff olarak çizilir (eklenen yeşil, silinen kırmızı/üstü çizili,
  değişen sarı) + üstte "N değişiklik · Uygula / Reddet / Kod diff'i" bandı.

### 4. Linter (`lint/`)
`PipelineLinter` arayüzü; GitHub için `ActionlintLinter`: `actionlint -format '{{json .}}' <dosya>` (stdin için
`-` + `-stdin-filename`). Sonuç: `LintIssue(line, column, message, kind)`.
- Editörde `ExternalAnnotator` ile alt çizgi + gutter.
- Binary yoksa editör üstünde banner: "actionlint bulunamadı — brew install actionlint" + Settings'te yol.
- AI döngüsü aynı linter'ı geçici dosyada çalıştırır.

### 5. AI paneli (`ai/`, tool window `iForge AI`, sağ anchor)
Terminal değil, plugin'in kendi sohbet paneli (Ollama'nın ajan CLI'ı yok; Manual mod için değişikliği plugin'in
kontrol etmesi gerekiyor). Panel: hedef dosya (aktif workflow), sağlayıcı + model seçimi, mod (Auto / Manual),
mesaj geçmişi, döngü adımları (deneme 1/3: 2 lint hatası ...), mesaj kutusu.

`PipelineAgent` arayüzü: `suspend fun propose(currentYaml, instruction, lintIssues, history): String` (tüm YAML).
Prompt: "Yalnız tam workflow'u tek bir ```yaml bloğunda döndür". Yanıttan blok ayıklanır.
- `OllamaAgent`: HTTP `/api/chat` (`stream:false`). Local = `http://localhost:11434`, Ollama (cloud) = aynı API,
  `https://ollama.com` + API key. Model listesi `/api/tags`.
- `ClaudeAgent`: `claude -p --output-format json` (stdin'den prompt), `CLAUDE_CONFIG_DIR` profili.
- `CodexAgent`: `codex exec` ; `GeminiAgent`: `gemini -p`.

### 6. Düzeltme döngüsü (`ai/FixLoop`)
```
yaml = agent.propose(current, istek)
for (deneme in 1..maxDeneme):            # varsayılan 3
    issues = linter.lint(yaml)
    if issues.isEmpty() -> bitti
    if süre > toplamTimeout -> dur        # varsayılan 120 sn; her çağrıya ayrıca istek timeout'u (60 sn)
    yaml = agent.propose(yaml, "şu hataları düzelt", issues)
```
- Döngü panelde canlı görünür, "Durdur" butonu iptal eder (coroutine cancel + süreç öldürme).
- Limit aşılırsa son öneri kalan hatalarla birlikte gösterilir; Auto modda bile hatalı öneri otomatik uygulanmaz,
  Manual akışına düşer (kullanıcı onayı).
- Linter yoksa döngü atlanır, panelde uyarı.

### 7. Auto / Manual
- Auto: lint temiz öneri `WriteCommandAction` ile dokümana yazılır (tek Undo adımı), preview yenilenir.
- Manual: öneri uygulanmaz; preview diff moduna geçer, panelde de "Uygula / Reddet". "Kod diff'i" IntelliJ'in
  `DiffManager`'ını açar. Uygula -> Auto ile aynı yazma.

### 8. Ayarlar (Settings > Tools > LESS Pipeline)
actionlint yolu, varsayılan sağlayıcı/model, Ollama local URL, Ollama cloud URL + API key (`PasswordSafe`), mod,
max deneme, toplam timeout, istek timeout'u.

### 9. MCP (masaüstü AI uygulamalarından kullanım)
Claude Desktop, ChatGPT/Codex, Gemini gibi uygulamalar iForge'u MCP ile kullanır. Araçlar `iforge-core`'da bir kez
tanımlanır (ad, açıklama, JSON şema, handler), iki yerden açılır:
- **Plugin:** IntelliJ'in yerleşik MCP sunucusuna `mcpServer.mcpToolset` ile eklenir (less-ai-plugin'deki
  `ViewToolset` deseni; optional depends `com.intellij.mcpServer`). IntelliJ'in kendi "MCP istemcisini yapılandır"
  akışı Claude Desktop vb. için config'i yazar. Yalnız localhost.
- **Standalone:** Spring AI MCP server starter (streamable HTTP, `/mcp`). Keycloak (iforge realm) OAuth ile korunur,
  kimliksiz erişim yok.

Araçlar:
| Araç | İş |
|---|---|
| `list_pipelines` | Projedeki workflow dosyaları + sağlayıcı türü |
| `read_pipeline(path)` | YAML metni |
| `lint_pipeline(path \| yaml)` | actionlint sonuçları |
| `propose_change(path, yaml, summary)` | Öneriyi kaydeder, lint sonucunu + `changeId` döndürür; editörde Preview diff moduna geçer |
| `apply_change(changeId)` | Yalnız Auto modda ve lint temizse uygular; Manual'de "kullanıcı onayı bekleniyor" döner |
| `get_change_status(changeId)` | pending / applied / rejected |

- Manual mod MCP'de de geçerli: dış AI yalnız önerir, kullanıcı iForge'da Uygula/Reddet der.
- Düzeltme döngüsü burada dış AI'ın kendisinde: `propose_change` lint hatası dönerse AI yeniden önerir; aynı dosya
  için `maxDeneme` aşılırsa veya `toplamTimeout` geçerse araç reddeder (sayaç dosya başına, son başarılı öneriyle
  sıfırlanır).
- Dosya yolları proje köküne göre doğrulanır; kök dışına çıkan yol reddedilir.

## Aşamalar
0. İskeletler: `forge-hammer` paketi, `iforge/` repo (`iforge-core`), `less-iforge-plugin` modülü; derleme.
1. `forge-hammer`: GitHub Actions YAML -> graph + Preview (salt okunur), sandbox'ta örnek; plugin'de JCEF Preview,
   node'dan koda gitme.
2. actionlint: annotator + banner.
3. Pipeline AI paneli + OllamaAgent (local) + FixLoop + Auto mod.
4. Manual mod: preview'da diff + Uygula/Reddet + kod diff'i.
5. Claude / Codex / Gemini / Ollama cloud.
5b. MCP araçları: `iforge-core`'da tanım, plugin'de `mcpToolset` (standalone'da Spring AI ile, standalone aşamasında).
6. GitLab, Bitbucket, Azure (her biri: dosya tanıma, graph eşlemesi, linter: `gitlab-ci-lint` API / şema doğrulama).

## Açık sorular
- Karar verildi: "Ollama" = cloud (ollama.com + API key), "Ollama local" = localhost; AI paneli ayrı tool window.
- `iforge-standalone` ne zaman: plugin Aşama 4'ten sonra mı, paralel mi?
- Diğer sağlayıcılarda linter: GitLab'ın resmi lint'i API ister (token), Bitbucket/Azure'da resmi CLI linter yok.
