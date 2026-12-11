package me.lovelace.loveclaims.api;

import me.lovelace.loveclaims.LoveClaims;
import me.lovelace.loveclaims.manager.ClaimManager;
import me.lovelace.loveclaims.manager.RentalManager;
import me.lovelace.loveclaims.model.Claim;
import me.lovelace.loveclaims.model.TrustLevel;
import me.lovelace.loveclaims.model.UserData;
import org.bukkit.Location;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Основное API для взаимодействия с LoveClaims.
 * Используйте этот класс для интеграции с другими плагинами.
 *
 * Пример использования:
 * <pre>
 * LoveClaimsAPI api = LoveClaimsAPI.getInstance();
 * Optional<Claim> claim = api.getClaimAt(player.getLocation());
 * api.addPlayerToClaim(claim.get(), player, TrustLevel.BUILD);
 * </pre>
 */
public final class LoveClaimsAPI {

    private static LoveClaimsAPI instance;
    private final LoveClaims plugin;

    private LoveClaimsAPI(LoveClaims plugin) {
        this.plugin = plugin;
    }

    /**
     * Инициализировать API (вызывается внутри плагина).
     */
    public static void init(LoveClaims plugin) {
        if (instance == null) {
            instance = new LoveClaimsAPI(plugin);
        }
    }

    /**
     * Ids of the basic gems (rarity BASIC) that other plugins may hand out as rewards.
     * Improved, modified, hybrid and legendary gems are deliberately not offered: they are earned by crafting.
     */
    public List<String> getBasicGemIds() {
        var registry = plugin.getGemRegistry();
        if (registry == null) return List.of();
        List<String> ids = new ArrayList<>();
        for (var descriptor : registry.getAllDescriptors()) {
            if (descriptor.rarity() == me.lovelace.loveclaims.gems.GemRarity.BASIC) ids.add(descriptor.id());
        }
        return ids;
    }

    /**
     * Builds a basic gem item for a reward.
     *
     * @return the stack, or {@code null} when the id is unknown or the gem is not of BASIC rarity
     */
    public org.bukkit.inventory.ItemStack createBasicGem(String gemId, int amount) {
        if (gemId == null || !getBasicGemIds().contains(gemId.toLowerCase(Locale.ROOT))) return null;
        return plugin.getGemRegistry().createGemItem(gemId.toLowerCase(Locale.ROOT), Math.max(1, amount));
    }

    /**
     * Получить экземпляр API.
     * @return API экземпляр
     * @throws IllegalStateException если API не инициализирован
     */
    public static LoveClaimsAPI getInstance() {
        if (instance == null) {
            throw new IllegalStateException("LoveClaimsAPI not initialized!");
        }
        return instance;
    }

    /**
     * Проверить, инициализировано ли API.
     */
    public static boolean isInitialized() {
        return instance != null;
    }

    // ===== CLAIMS API =====

    /**
     * Получить клейм по координатам.
     * @param location Координаты
     * @return Optional с клеймом
     */
    public Optional<Claim> getClaimAt(Location location) {
        return plugin.getClaimManager().getClaimAt(location);
    }

    /**
     * Получить клейм по ID.
     * @param claimId ID клейма
     * @return Optional с клеймом
     */
    public Optional<Claim> getClaimById(UUID claimId) {
        return plugin.getClaimManager().getClaimById(claimId);
    }

    /**
     * Получить все клеймы (игроков и кланов).
     * @return Список всех клеймов
     */
    public Collection<Claim> getAllClaims() {
        return plugin.getClaimManager().getAllClaims();
    }

    /**
     * Получить все клановые клеймы.
     * @return Список клановых клеймов
     */
    public List<Claim> getAllClanClaims() {
        return plugin.getClaimManager().getAllClanClaims();
    }

    /**
     * Получить клановый клейм по ID клана (ownerUuid).
     * @param clanId ID клана
     * @return Optional с клеймом
     */
    public Optional<Claim> getClanClaim(UUID clanId) {
        return plugin.getClaimManager().getClanClaimByClanId(clanId);
    }

    /**
     * Получить все клеймы игрока.
     * @param player Игрок
     * @return Список клеймов игрока
     */
    public List<Claim> getPlayerClaims(OfflinePlayer player) {
        if (player == null || player.getUniqueId() == null) {
            return Collections.emptyList();
        }
        return plugin.getClaimManager().getClaimsByOwner(player.getUniqueId());
    }

    /**
     * Получить все клеймы, где игрок имеет доступ.
     * @param player Игрок
     * @return Список клеймов с доступом
     */
    public List<Claim> getPlayerAccessibleClaims(OfflinePlayer player) {
        if (player == null || player.getUniqueId() == null) {
            return Collections.emptyList();
        }
        return plugin.getClaimManager().getClaimsByPlayer(player.getUniqueId());
    }

    /**
     * Создать новый клейм игрока.
     * @param world Мир
     * @param box Границы
     * @param owner Владелец
     * @param anchorLocation Место якоря
     * @return Созданный клейм либо {@code null}, если границы пересекают существующий клейм
     */
    public Claim createClaim(World world, BoundingBox box, UUID owner, Location anchorLocation) {
        if (overlapsExistingClaim(world, box, "клейм игрока")) {
            return null;
        }
        Claim claim = new Claim(UUID.randomUUID(), world, box, owner, anchorLocation);
        claim.setClaimType(Claim.ClaimType.PLAYER); // Отмечаем как клейм игрока
        plugin.getClaimManager().addClaimToCache(claim);
        plugin.getStorage().saveClaimAsync(claim);
        return claim;
    }

    /**
     * Клеймы не пересекаются и не вкладываются друг в друга — ни клейм игрока в клановый,
     * ни наоборот. Проверка живёт здесь, а не у вызывающего: реестр клеймов один, и правило
     * должно держаться в нём, иначе его пришлось бы дублировать в каждом плагине, который
     * умеет создавать клеймы, и любой пропуск ломал бы правило молча.
     *
     * Собственные пути плагина (установка якоря, изменение границ) проверяют пересечение сами;
     * до этой правки внешний вызов через API был единственной дырой в правиле.
     */
    private boolean overlapsExistingClaim(World world, BoundingBox box, String what) {
        if (world == null || box == null) {
            return true;
        }
        if (!plugin.getClaimManager().checkOverlap(world, box)) {
            return false;
        }
        plugin.getLogger().warning("Отказано в создании: " + what
                + " пересекает существующий клейм в мире " + world.getName()
                + " (" + (int) box.getMinX() + ", " + (int) box.getMinZ() + ").");
        return true;
    }

    /**
     * Создать новый клановый клейм.
     * @param world Мир
     * @param box Границы
     * @param clanId ID клана (будет владельцем)
     * @param anchorLocation Место якоря
     * @return Созданный клановый клейм
     */
    public Claim createClanClaim(World world, BoundingBox box, UUID clanId, Location anchorLocation) {
        return createClanClaim(world, box, clanId, anchorLocation, null);
    }

    /**
     * Создать новый клановый клейм.
     * @param world Мир
     * @param box Границы
     * @param clanId ID клана (будет владельцем)
     * @param anchorLocation Место якоря
     * @param ownerDisplayName Отображаемое имя клана (тег/название), показывается вместо
     *                         дефолтной надписи "Клан" при входе/выходе из территории.
     * @return Созданный клановый клейм либо {@code null}, если границы пересекают
     *         существующий клейм — клановую территорию нельзя положить поверх чужой земли
     */
    public Claim createClanClaim(World world, BoundingBox box, UUID clanId, Location anchorLocation, String ownerDisplayName) {
        if (overlapsExistingClaim(world, box, "клановая территория")) {
            return null;
        }
        Claim claim = new Claim(UUID.randomUUID(), world, box, clanId, anchorLocation);
        // clanId не является UUID игрока, поэтому конструктор Claim ошибочно
        // генерирует имя "Клейм null" через Bukkit.getOfflinePlayer(clanId).
        // Сбрасываем его, чтобы отображалось дефолтное название клановой территории.
        claim.setName(null);
        claim.setClaimType(Claim.ClaimType.CLAN);
        claim.setClanTerritory(true);
        claim.setOwnerDisplayName(ownerDisplayName);
        plugin.getClaimManager().addClaimToCache(claim);
        plugin.getStorage().saveClaimAsync(claim);
        return claim;
    }

    /**
     * Обновить отображаемое имя клана-владельца во всех его клановых клеймах.
     * Вызывается LoveClans при переименовании клана/смене тега, чтобы надпись
     * "владелец: ..." при входе на территорию оставалась актуальной.
     * @param clanId ID клана
     * @param newDisplayName Новое отображаемое имя
     */
    public void updateClanClaimOwnerName(UUID clanId, String newDisplayName) {
        if (clanId == null) {
            return;
        }
        for (Claim claim : plugin.getClaimManager().getAllClanClaims()) {
            if (clanId.equals(claim.getOwnerUuid())) {
                claim.setOwnerDisplayName(newDisplayName);
                plugin.getStorage().saveClaimAsync(claim);
            }
        }
    }

    /**
     * Удалить клейм.
     * @param claimId ID клейма
     */
    public void deleteClaim(UUID claimId) {
        plugin.getClaimManager().getClaimById(claimId).ifPresent(claim -> {
            plugin.getStorage().deleteClaimAsync(claimId);
            plugin.getClaimManager().removeClaimFromCache(claimId);
        });
    }

    /**
     * Добавить игрока в клейм.
     * @param claim Клейм
     * @param player Игрок
     * @param trustLevel Уровень доступа
     */
    public void addPlayerToClaim(Claim claim, OfflinePlayer player, TrustLevel trustLevel) {
        claim.setTrust(player.getUniqueId(), trustLevel);
        plugin.getClaimManager().syncTrustGranted(claim, player.getUniqueId());
        plugin.getStorage().saveMemberAsync(claim.getId(), player.getUniqueId(), trustLevel);
    }

    /**
     * Удалить игрока из клейма.
     * @param claim Клейм
     * @param player Игрок
     */
    public void removePlayerFromClaim(Claim claim, OfflinePlayer player) {
        claim.removePlayer(player.getUniqueId());
        plugin.getClaimManager().syncTrustRevoked(claim, player.getUniqueId());
        plugin.getStorage().removeMemberAsync(claim.getId(), player.getUniqueId());
    }

    /**
     * Удалить участника клана из клейма.
     * @param claimId ID клейма
     * @param playerUuid UUID игрока
     */
    public void removeClanMemberFromClaim(UUID claimId, UUID playerUuid) {
        plugin.getClaimManager().getClaimById(claimId).ifPresent(claim -> {
            claim.removePlayer(playerUuid);
            plugin.getClaimManager().syncTrustRevoked(claim, playerUuid);
            plugin.getStorage().removeMemberAsync(claimId, playerUuid);
        });
    }

    /**
     * Получить уровень доступа игрока к клейму.
     * @param claim Клейм
     * @param player Игрок
     * @return Уровень доступа
     */
    public TrustLevel getTrustLevel(Claim claim, OfflinePlayer player) {
        return claim.getTrust(player.getUniqueId());
    }

    /**
     * Проверить, имеет ли игрок доступ к клейму.
     * @param claim Клейм
     * @param player Игрок
     * @param requiredLevel Требуемый уровень
     * @return true если есть доступ
     */
    public boolean hasAccess(Claim claim, OfflinePlayer player, TrustLevel requiredLevel) {
        if (claim == null || player == null || requiredLevel == null) {
            return false;
        }
        TrustLevel trust = claim.getTrust(player.getUniqueId());
        return trust != null && trust.ordinal() >= requiredLevel.ordinal();
    }

    /**
     * Динамическое управление ролями из других плагинов (например, Clans).
     * <p>
     * <b>Логика работы:</b>
     * <ul>
     * <li>При запрете {@link ClaimPermission#BUILD}, уровень игрока понижается до {@link TrustLevel#CONTAINER}.
     *     Это сделано для того, чтобы игрок, которому запретили строить, все еще мог пользоваться сундуками, если это разрешено.
     *     Если у игрока был уровень {@link TrustLevel#MANAGER}, он также будет понижен.</li>
     * <li>При разрешении {@link ClaimPermission#BUILD}, уровень игрока устанавливается в {@link TrustLevel#BUILD}.</li>
     * <li>При запрете {@link ClaimPermission#CONTAINER}, если у игрока нет права на строительство (уровень ниже {@link TrustLevel#BUILD}),
     *     он полностью удаляется из клейма.</li>
     * <li>При разрешении {@link ClaimPermission#CONTAINER}, если у игрока еще нет доступа к контейнерам,
     *     ему выдается уровень {@link TrustLevel#CONTAINER}. Это не затронет игроков с более высокими правами (например, {@link TrustLevel#BUILD}).</li>
     * </ul>
     *
     * @param claimId        ID клейма
     * @param playerUuid     UUID игрока
     * @param permission     Тип разрешения
     * @param state          Новое состояние (true - разрешить, false - запретить)
     */
    public void updatePlayerRole(UUID claimId, UUID playerUuid, ClaimPermission permission, boolean state) {
        if (claimId == null || playerUuid == null || permission == null) return;

        plugin.getClaimManager().getClaimById(claimId).ifPresent(claim -> {
            TrustLevel currentLevel = claim.getTrust(playerUuid);
            if (currentLevel == null) {
                currentLevel = TrustLevel.NONE;
            }

            if (!state && permission == ClaimPermission.BUILD) {
                // Запретили строить. Понижаем до CONTAINER.
                claim.setTrust(playerUuid, TrustLevel.CONTAINER);
                plugin.getClaimManager().syncTrustGranted(claim, playerUuid);
                plugin.getStorage().saveMemberAsync(claim.getId(), playerUuid, TrustLevel.CONTAINER);
            } else if (state && permission == ClaimPermission.BUILD) {
                // Разрешили строить
                claim.setTrust(playerUuid, TrustLevel.BUILD);
                plugin.getClaimManager().syncTrustGranted(claim, playerUuid);
                plugin.getStorage().saveMemberAsync(claim.getId(), playerUuid, TrustLevel.BUILD);
            } else if (!state && permission == ClaimPermission.CONTAINER) {
                // Запретили сундуки. Если строить тоже нельзя (уровень ниже BUILD) — удаляем из клейма
                if (currentLevel.ordinal() < TrustLevel.BUILD.ordinal()) {
                    claim.removePlayer(playerUuid);
                    plugin.getClaimManager().syncTrustRevoked(claim, playerUuid);
                    plugin.getStorage().removeMemberAsync(claim.getId(), playerUuid);
                }
            } else if (state && permission == ClaimPermission.CONTAINER) {
                // Разрешили сундуки. Если уровень ниже CONTAINER, ставим CONTAINER
                if (currentLevel.ordinal() < TrustLevel.CONTAINER.ordinal()) {
                    claim.setTrust(playerUuid, TrustLevel.CONTAINER);
                    plugin.getClaimManager().syncTrustGranted(claim, playerUuid);
                    plugin.getStorage().saveMemberAsync(claim.getId(), playerUuid, TrustLevel.CONTAINER);
                }
            }

            plugin.getStorage().saveClaimAsync(claim);
        });
    }

    /**
     * Динамическое управление ролями из других плагинов (например, Clans).
     * @deprecated Используйте {@link #updatePlayerRole(UUID, UUID, ClaimPermission, boolean)} вместо этого метода
     *
     * @param claimId        ID клейма
     * @param playerUuid     UUID игрока
     * @param permissionType Тип разрешения (BUILD, CONTAINERS и т.д.)
     * @param state          Новое состояние
     */
    @Deprecated(forRemoval = true)
    public void updatePlayerRole(UUID claimId, UUID playerUuid, String permissionType, boolean state) {
        if (permissionType == null) return;

        ClaimPermission permission = null;
        try {
            permission = ClaimPermission.valueOf(permissionType.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            // Игнорируем неверный тип разрешения
        }

        if (permission != null) {
            updatePlayerRole(claimId, playerUuid, permission, state);
        }
    }

    /**
     * Показать игроку визуальные границы вокруг BoundingBox.
     * Эта визуализация использует BlockDisplay entities и не конфликтует с блоками в мире.
     *
     * @param player Игрок, которому нужно показать границы
     * @param box BoundingBox (область), которую нужно подсветить
     * @param durationTicks Время отображения в тиках (20 тиков = 1 секунда)
     */
    public void showBorder(Player player, BoundingBox box, long durationTicks) {
        if (player == null || !player.isOnline() || box == null) return;
        me.lovelace.loveclaims.task.BorderDisplayTask.showBorder(plugin, player, box, durationTicks);
    }

    /**
     * Показать игроку визуальные границы вокруг BoundingBox для конкретного клейма.
     * В отличие от {@link #showBorder(Player, BoundingBox, long)}, зная claimId, можно
     * применить особые правила отображения — например, клановая территория всегда
     * подсвечивается красным стеклом вне зависимости от {@code border.material} в конфиге
     * (см. {@link me.lovelace.loveclaims.task.BorderDisplayTask#showBorder(LoveClaims, Player, BoundingBox, long, UUID)}).
     *
     * @param player Игрок, которому нужно показать границы
     * @param box BoundingBox (область), которую нужно подсветить
     * @param durationTicks Время отображения в тиках (20 тиков = 1 секунда)
     * @param claimId ID клейма, которому принадлежит эта граница
     */
    public void showBorder(Player player, BoundingBox box, long durationTicks, java.util.UUID claimId) {
        if (player == null || !player.isOnline() || box == null) return;
        me.lovelace.loveclaims.task.BorderDisplayTask.showBorder(plugin, player, box, durationTicks, claimId);
    }

    /**
     * Принудительно скрыть визуальные границы для игрока.
     *
     * @param player Игрок
     */
    public void hideBorder(Player player) {
        if (player == null) return;
        me.lovelace.loveclaims.task.BorderDisplayTask.hideBorder(player);
    }

    /**
     * Проверяет, пересекается ли переданный BoundingBox с каким-либо существующим клеймом.
     * Это полезно для интеграции с другими плагинами (например, кланами),
     * чтобы убедиться, что их регион не накладывается на клейм.
     *
     * @param world Мир
     * @param box   Границы для проверки
     * @return true если пересекается, false если свободно
     */
    public boolean checkOverlap(World world, BoundingBox box) {
        return plugin.getClaimManager().checkOverlap(world, box);
    }

    /**
     * Проверяет, пересекается ли переданный BoundingBox с каким-либо существующим клеймом,
     * игнорируя указанный клейм (полезно при расширении).
     *
     * @param world         Мир
     * @param box           Границы для проверки
     * @param ignoreClaimId ID клейма, который нужно игнорировать
     * @return true если пересекается, false если свободно
     */
    public boolean checkOverlap(World world, BoundingBox box, UUID ignoreClaimId) {
        return plugin.getClaimManager().checkOverlap(world, box, ignoreClaimId);
    }

    /**
     * Меняет границы существующего клейма (расширение территории клана). Границы обновляются
     * атомарно: сначала проверка пересечений с остальными клеймами, затем замена в чанковом кэше
     * и сохранение. Должен вызываться с главного потока.
     *
     * @param claimId ID клейма
     * @param newBox  новые границы
     * @return true если границы применены; false если клейм не найден, мир не загружен или
     *         новые границы пересекают чужой клейм (тогда ничего не меняется)
     */
    public boolean resizeClaim(UUID claimId, BoundingBox newBox) {
        if (claimId == null || newBox == null) return false;
        Optional<Claim> opt = plugin.getClaimManager().getClaimById(claimId);
        if (opt.isEmpty()) return false;
        Claim claim = opt.get();
        World world = claim.getWorld();
        if (world == null) return false;
        if (plugin.getClaimManager().checkOverlap(world, newBox, claimId)) return false;
        // getBoundingBox() отдаёт внутреннюю ссылку: клонируем до замены, иначе кэш чанков
        // не узнает, из каких чанков клейм нужно убрать.
        BoundingBox oldBox = claim.getBoundingBox().clone();
        claim.setBoundingBox(newBox.clone());
        plugin.getClaimManager().resizeClaimInCache(claim, oldBox);
        plugin.getStorage().saveClaimAsync(claim);
        return true;
    }

    /**
     * Устанавливает статус клановой территории для клейма.
     * @param claimId ID клейма
     * @param status true, если это клановая территория, false иначе
     */
    public void setClanTerritory(UUID claimId, boolean status) {
        plugin.getClaimManager().getClaimById(claimId).ifPresent(claim -> {
            claim.setClanTerritory(status);
            plugin.getStorage().saveClaimAsync(claim);
        });
    }

    /**
     * Устанавливает/снимает режим осады для клейма.
     * @param claimId ID клейма
     * @param active true, если режим осады активен, false иначе
     */
    public void setSiegeMode(UUID claimId, boolean active) {
        plugin.getClaimManager().getClaimById(claimId).ifPresent(claim -> {
            claim.setUnderSiege(active);
            plugin.getStorage().saveClaimAsync(claim);
        });
    }

    /**
     * Возвращает локацию блока-якоря (баннера) клейма.
     * @param claimId ID клейма
     * @return Локация якоря или null, если клейм не найден
     */
    public Location getClaimAnchor(UUID claimId) {
        return plugin.getClaimManager().getClaimById(claimId)
                .map(Claim::getAnchorLocation)
                .orElse(null);
    }

    /**
     * Проверяет, находится ли указанная локация вне BoundingBox клейма.
     * @param claimId ID клейма
     * @param loc Локация для проверки
     * @return true, если локация вне клейма, false если внутри или клейм не найден
     */
    public boolean isOutsideClaim(UUID claimId, Location loc) {
        return plugin.getClaimManager().getClaimById(claimId)
                .map(claim -> !claim.getBoundingBox().contains(loc.getX(), loc.getY(), loc.getZ()))
                .orElse(true); // Если клейм не найден, считаем, что локация "вне"
    }

    // ===== USER DATA API =====

    public Optional<UserData> getUserData(OfflinePlayer player) {
        if (player == null || player.getUniqueId() == null) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(plugin.getUserManager().getUserData(player.getUniqueId()));
        } catch (Exception e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "Failed to get user data for " + player.getName(), e);
            return Optional.empty();
        }
    }

    public int getMemberLimit(OfflinePlayer player) {
        return getUserData(player).map(UserData::getBonusMemberLimit).orElse(0);
    }

    // ===== RENTAL API =====

    public List<Claim> getAllRentalPlots() {
        return plugin.getClaimManager().getAllRentalPlots();
    }

    public Optional<Claim> getRentalPlotByName(String name) {
        UUID plotId = plugin.getRentalManager().getPlotIdByName(name);
        if (plotId != null) {
            return plugin.getClaimManager().getClaimById(plotId);
        }
        return Optional.empty();
    }

    public boolean isRented(Claim plot) {
        return plot.isRented();
    }

    public long getRentalEndTime(Claim plot) {
        return plot.getRentalEndTime();
    }

    public long getRentalPrice(Claim plot) {
        return plot.getRentalPrice();
    }

    // ----- Trade points (market stalls) -----

    /** {@code true} if the claim is a rentable market stall (not a classic rental plot). */
    public boolean isTradePoint(Claim claim) {
        return claim != null && claim.isTradePoint();
    }

    /** All trade points, free and rented. */
    public List<Claim> getTradePoints() {
        return plugin.getClaimManager().getAllRentalPlots().stream().filter(Claim::isTradePoint).toList();
    }

    /** {@code true} while the point has a tenant: rented, or past its term but inside the grace period. */
    public boolean hasTenant(Claim point) {
        return point != null && plugin.getRentalManager().hasTenant(point);
    }

    /** {@code true} when the tenant's term is over and only the grace period keeps them on the point. */
    public boolean isInGrace(Claim point) {
        return point != null && plugin.getRentalManager().isInGrace(point);
    }

    /** Cost of one more rental period for this point. */
    public long getRenewCost(Claim point) {
        return plugin.getRentalManager().getRenewCost(point);
    }

    /**
     * Registers who may pay a trade point's rent from stored funds while the tenant is offline.
     * One payer per server; a later registration replaces the earlier one.
     */
    public void registerTradePointRentPayer(TradePointRentPayer payer) {
        plugin.getRentalManager().setTradePointRentPayer(payer);
    }

    /** Removes {@code payer} if it is still the registered one (call from the owning plugin's onDisable). */
    public void unregisterTradePointRentPayer(TradePointRentPayer payer) {
        if (plugin.getRentalManager().getTradePointRentPayer() == payer) {
            plugin.getRentalManager().setTradePointRentPayer(null);
        }
    }

    /** A trade point by its id (the plot name), free or rented. */
    public Optional<Claim> getTradePointByName(String id) {
        return getRentalPlotByName(id).filter(Claim::isTradePoint);
    }

    /** Outcome of {@link #createTradePoint}. */
    public record CreateResult(Status status, Claim point) {
        public enum Status { OK, BAD_ID, ID_TAKEN, OVERLAP, BAD_PRICE }

        public boolean ok() { return status == Status.OK; }
    }

    /**
     * Creates a free trade point: the zone is built from the two corner blocks (see
     * {@link TradePointRules#zoneFromCorners}), {@code id} becomes the plot name, {@code home} is where
     * the trader stands. Refuses a bad or taken id, a zone that overlaps any other claim and a negative
     * price. Main thread only.
     *
     * @param price the rent for one period in LoveEconomy units
     */
    public CreateResult createTradePoint(String id, World world, Location corner1, Location corner2, Location home, long price) {
        if (!TradePointRules.isValidId(id)) return new CreateResult(CreateResult.Status.BAD_ID, null);
        if (price < 0) return new CreateResult(CreateResult.Status.BAD_PRICE, null);
        if (plugin.getRentalManager().getPlotIdByName(id) != null) return new CreateResult(CreateResult.Status.ID_TAKEN, null);
        BoundingBox box = TradePointRules.zoneFromCorners(corner1.getBlockX(), corner1.getBlockY(), corner1.getBlockZ(),
                corner2.getBlockX(), corner2.getBlockY(), corner2.getBlockZ());
        if (plugin.getClaimManager().checkOverlap(world, box)) return new CreateResult(CreateResult.Status.OVERLAP, null);

        Claim point = new Claim(UUID.randomUUID(), world, box, null, home);
        point.setName(id);
        point.setParentClaimId(UUID.nameUUIDFromBytes("SERVER_RENTAL".getBytes()));
        point.setIndicatorType(me.lovelace.loveclaims.model.IndicatorType.NONE);
        point.setPlotType(me.lovelace.loveclaims.model.PlotType.TRADE_POINT);
        point.setRentalPrice(price);
        if (home != null) point.setHomeLocation(home);
        plugin.getClaimManager().addClaimToCache(point);
        plugin.getStorage().saveClaimAsync(point);
        plugin.getRentalManager().registerPlotName(id, point.getId());
        return new CreateResult(CreateResult.Status.OK, point);
    }

    /**
     * Deletes a trade point for good (its tenant, if any, loses it). {@link TradePointDeletedEvent}
     * follows from the claim cache, so LoveShops removes its NPCs and data. Main thread only.
     */
    public boolean deleteTradePoint(UUID claimId) {
        Optional<Claim> found = getClaimById(claimId).filter(Claim::isTradePoint);
        if (found.isEmpty()) return false;
        Claim point = found.get();
        String name = point.getName();
        plugin.getRentalManager().removeLandlord(point);
        plugin.getStorage().deleteClaimAsync(claimId);
        plugin.getClaimManager().removeClaimFromCache(claimId);
        if (name != null) plugin.getRentalManager().unregisterPlotName(name);
        return true;
    }

    /** Sets the rent of one period (LoveEconomy units). */
    public void setTradePointPrice(Claim point, long price) {
        if (point == null || !point.isTradePoint() || price < 0) return;
        point.setRentalPrice(price);
        plugin.getStorage().saveClaimAsync(point);
    }

    /** Admin: gives the point to {@code tenant} until {@code endTime} (epoch millis) without any payment. Main thread only. */
    public void assignTradePointTenant(Claim point, UUID tenant, long endTime) {
        if (point == null || !point.isTradePoint() || tenant == null) return;
        plugin.getRentalManager().assign(point, tenant, endTime);
        plugin.getStorage().saveClaimAsync(point);
    }

    /** Takes the point back from its tenant ({@link TradePointReleasedEvent} follows). Main thread only. */
    public void releaseTradePointTenant(Claim point, ReleaseReason reason) {
        if (point == null || !point.isTradePoint() || !hasTenant(point)) return;
        plugin.getRentalManager().release(point, reason == null ? ReleaseReason.ADMIN : reason);
        plugin.getStorage().saveClaimAsync(point);
    }

    /** Rents a free point for {@code periods} periods, paying from the player's coins; same rules as the sign. Main thread only. */
    public TradePointRentOutcome rentTradePoint(Player player, Claim point, int periods) {
        return plugin.getRentalManager().rentTradePoint(player, point, periods);
    }

    /** The tenant prepays {@code periods} more periods. Main thread only. */
    public TradePointRentOutcome extendTradePoint(Player player, Claim point, int periods) {
        return plugin.getRentalManager().extendTradePointPaid(player, point, periods);
    }

    /** The tenant prepays {@code days} days of rent. If in grace, a +40% penalty is applied. */
    public TradePointRentOutcome extendTradePointDays(Player player, Claim point, int days) {
        return plugin.getRentalManager().extendTradePointDays(player, point, days);
    }

    /** Price of 1 day rent, including 40% penalty if in grace. */
    public long getTradePointDayCost(Claim point) {
        return plugin.getRentalManager().getTradePointDayCost(point);
    }

    /** Price of renting a free point for {@code periods} periods. */
    public long getTradePointRentCost(Claim point, int periods) {
        return plugin.getRentalManager().getTradePointRentCost(point, periods);
    }

    public int getTradePointMaxRentPeriods() { return plugin.getRentalManager().getTradePointMaxRentPeriods(); }

    public int getTradePointMaxExtendPeriods(Claim point) { return plugin.getRentalManager().getTradePointMaxExtendPeriods(point); }

    public long getTradePointPeriodMillis() { return plugin.getRentalManager().getTradePointPeriodMillis(); }

    public long getTradePointGraceMillis() { return plugin.getRentalManager().getTradePointGraceMillis(); }

    // ----- Taxer NPC ("Сборщик налогов") -----

    /** Spawns a taxer NPC at {@code location}; {@code false} when the configured NPC provider is not available. */
    public boolean spawnTaxer(Location location) {
        if (location == null || location.getWorld() == null) return false;
        return plugin.getRentalManager().spawnTaxer(location);
    }

    /** Removes all taxer NPCs, also those that survived a restart; returns how many. */
    public int removeTaxers() {
        return plugin.getRentalManager().removeAllTaxers();
    }

    public Optional<Location> getTaxerLocation() {
        return plugin.getRentalManager().findTaxerLocation();
    }

    /** Reassigns the trade point to a new tenant without resetting rent duration or releasing warehouse. */
    public void transferTenant(Claim point, UUID newTenant) {
        if (point != null && newTenant != null) {
            plugin.getRentalManager().transferTenant(point, newTenant);
        }
    }


    // ===== ASYNC API =====

    public CompletableFuture<UserData> loadUserDataAsync(OfflinePlayer player) {
        return plugin.getStorage().loadUserData(player.getUniqueId());
    }

    public void saveUserDataAsync(OfflinePlayer player) {
        getUserData(player).ifPresent(data -> plugin.getStorage().saveUserDataAsync(data));
    }

    public CompletableFuture<Claim> loadClaimAsync(UUID claimId) {
        if (claimId == null) {
            return CompletableFuture.completedFuture(null);
        }
        return plugin.getStorage().loadClaimAsync(claimId);
    }

    public void saveClaimAsync(Claim claim) {
        plugin.getStorage().saveClaimAsync(claim);
    }
}
