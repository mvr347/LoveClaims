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
