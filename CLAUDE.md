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
