# LoveClaims — заметки для Claude

- **Bypass (2026-12-10).** `/lea bypass` (через `LoveCore.bypassing(player)`) снимает: лимит числа клеймов (`AnchorListener`, `MainCommand`), прогрев и кулдаун
  телепорта (`ClaimTeleport.skipsWait`), лимит аренды и цену первой аренды (`RentalPaymentGUI`, `RentalManager.rentTradePoint`). НЕ снимает защиту
  (`ProtectionListener`, `BedrockGuardListener`, контейнеры) и налог аренды — он списывается и у офлайн-арендатора, а у офлайн-игрока bypass не бывает.
- **Награды гемами из других плагинов:** `LoveClaimsAPI#getBasicGemIds()` / `createBasicGem(id, amount)` (только редкость BASIC: `domain`, `demos`, `ceres`, `vita`).
  Улучшенные/модифицированные/легендарные гемы создаются крафтом и мастером, наградой их не отдаём. Зовут рефлексией (нет жёсткой зависимости).
- Сборка: офлайн `mvn -o test` не работает (нет LoveClans и MockBukkit в локальном репозитории) — собирать онлайн, `JAVA_HOME=/usr/lib/jvm/java-25-openjdk-amd64 mvn test`.
- Ветка по умолчанию — `master`.

- **Ядра якоря: текстура по тирам (владелец, 2026-12-13).** `anchore-core-tier-1/2/3.png`; id `voidcore:anchore-core-tier-N` - предположение (пространство имён и дефис в «anchore» взяты из имён файлов владельца), проверить на сервере.
  Живой `config.yml` держит общее старое `voidcore:anchor_core`: `AnchorCores#coreId` читает ровно это значение (и пустое) как «умолчание тира», свой id владельца не трогает.

- **Рецепты ядер и якорей не используют `ExactChoice` (2026-12-17, Soulshale).** Soulshale не поддерживает `RecipeChoice.ExactChoice`, поэтому `core_craft_2/3` и ингредиенты `core:N` в `anchors.yml` (7 рецептов) не крафтились. Теперь это `MaterialChoice` материала ядра,
  а точный тир проверяет `GemCraftListener#onPrepareGemCraft` (шаг 0b): `AnchorCores.requiredCores` / `GemRegistry#requiredCores` против ядер в сетке (`AnchorCores.coresMatch`). Без этой проверки обычный медный слиток в центре дал бы ядро.
  Новый рецепт с ядром в ингредиентах обязан попасть в этот список требований (для anchors.yml это происходит само, число считается по вхождениям символа в форму). На живом Soulshale и Paper не проверено: ядро нужного тира крафтится, медный слиток и ядро другого тира - нет.

- **Границы клейма: 12 лучей вместо сотен сущностей (2026-12-19).** `BorderBeams` рисует каркас из 12 `BlockDisplay` (по одному на ребро, растянут трансформацией), видимых только игроку. Раньше `BorderDisplayTask`/`BlockPreviewTask` создавали по `ItemDisplay` с новым профилем головы на каждый блок ребра (1000+ сущностей за тик на большом клейме, «остановка всех миров» ~100 мс), а предпросмотр при установке ещё и показывался всем игрокам рядом. Кнопка «Границы» — Вк в Header меню клейма (слот 4, при слиянии 3/5), реагирует на любой клик; слот 0 — только иконка. MockBukkit не умеет display-сущности (`setVisibleByDefault` не реализован), поэтому сам показ проверяется только на сервере: `border.view-range`/`border.beam-thickness` подобраны без живой проверки.

- **`AnchorUpgradeGUI#backToHub` звал команду ремесленника внутри клика и снимал окно `craftsman_back_until` сразу (2026-12-21).** Тот же сбой, что у мастерской LoveTweaks (разделы не открывались, возможно на Soulshale): ядро, ставящее команды в очередь, выполняло их без окна. Теперь на следующий тик, окно истекает по метке времени (`LoveTweaks` проверяет её значение). Не проверено на живом сервере.

- **Меню для `/menutest` (LoveCore, 2026-12-21)**: список в `gui/ClaimMenuPreviews`, отдаётся `LoveClaims#menuPreviews()`/`menuPreviewStates()`. Без состояний — свой клейм; любое состояние (или нет клейма) — демо-клейм и демо-участок в памяти, не регистрируются и не сохраняются. Конфирмы гемов не добавлены (нужен предмет гема). Открывашка обязана только открывать. Новое меню — добавить в список. Не проверено на живом сервере.

- **Coin glyphs must go through `OwnContent.glyphs` before the PlaceholderAPI check (2026-12-25).** `CoinFormat.resolveGlyphs` still relied on PlaceholderAPI, so without it prices showed raw
  `%img_…%` although the content module has the image. When a plugin moves to another content source, check every place that resolves `%img_`.

- **Переименование команды не меняет живые конфиги (2026-12-25, `/ac` -> `/claim`).** Старое имя осталось в уже лежащих `lang.yml` (чинит `ConfigManager#renameOldCommand`), в `command: ac` хаба LoveTweaks (подменяется в `CraftsmanHub`) и в плейсхолдерах `%advancedclaims_` у `scoreboard.yml` LoveEssential (`ModuleConfigs#renameClaimsPlaceholders`). Переименовывая команду или идентификатор PAPI, грепать все репозитории и папку живого сервера.

- **Мёртвая текстура головы = обычный Стив (2026-12-29).** Стрелка «дальше» (`9c8c2a01…`, 65 символов) стояла в `HeadTextures` и `heads.yml`. Хеш длиннее 64 символов или посторонняя буква в base64 не открывается никогда; проверять `love.py heads` (без сети ловит битые, с сетью и 404).
  Старый `heads.yml` на сервере переживает обновление jar, поэтому битое значение из файла заменяется значением из плагина (`HeadValues`). На живом сервере не проверено.

- **Хеш правильной длины всё равно может не существовать (2026-12-29).** textures.minecraft.net отвечал 404 ещё на ~80 значений, и в игре это голова Стива. Новую текстуру брать только после `love.py heads` с сетью (каждая должна отвечать 200); старый yml на живом сервере перекрывает значение из jar и правится отдельно.

- **У улучшенных гемов нет крафта на верстаке (владелец, 2026-12-29).** `GemRegistry` пропускает редкости IMPROVED и MODIFIED, даже если в живом `gems.yml` остался блок `recipe`: удалить секцию из jar мало,
  серверный файл сам не меняется. Подсказки про «верстак» в живом `lang.yml` заменяет `ConfigManager`.
