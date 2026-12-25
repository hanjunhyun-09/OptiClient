package dev.opticlient.fabric;

import dev.opticlient.core.GameInfo;
import dev.opticlient.core.OptiCore;
import dev.opticlient.core.Target;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.option.GameOptions;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.registry.Registries;
import net.minecraft.item.ItemStack;
import net.minecraft.world.LightType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class FabricGameInfo implements GameInfo {
    static final FabricGameInfo INSTANCE = new FabricGameInfo();

    private static MinecraftClient mc() {
        return MinecraftClient.getInstance();
    }

    @Override
    public int fps() {
        return mc().getCurrentFps();
    }

    @Override
    public double x() {
        return mc().player.getX();
    }

    @Override
    public double y() {
        return mc().player.getY();
    }

    @Override
    public double z() {
        return mc().player.getZ();
    }

    @Override
    public float yaw() {
        return mc().player.getYaw();
    }

    @Override
    public String biome() {
        MinecraftClient mc = mc();
        if (mc.world == null) return "-";
        return mc.world.getBiome(mc.player.getBlockPos()).getKey().map(k -> k.getValue().getPath()).orElse("?");
    }

    @Override
    public int ping() {
        ClientPlayNetworkHandler nh = mc().getNetworkHandler();
        if (nh == null) return -1;
        PlayerListEntry e = nh.getPlayerListEntry(mc().player.getUuid());
        return e == null ? -1 : e.getLatency();
    }

    @Override
    public double speed() {
        return OptiClientMod.speed;
    }

    @Override
    public boolean key(Key k) {
        GameOptions o = mc().options;
        switch (k) {
            case FORWARD: return o.forwardKey.isPressed();
            case LEFT: return o.leftKey.isPressed();
            case BACK: return o.backKey.isPressed();
            case RIGHT: return o.rightKey.isPressed();
            case JUMP: return o.jumpKey.isPressed();
            case SNEAK: return o.sneakKey.isPressed();
            case ATTACK: return o.attackKey.isPressed();
            case USE: return o.useKey.isPressed();
            default: return false;
        }
    }

    @Override
    public Object armor(int slot) {
        // 인벤토리 armor 리스트는 0=부츠 ... 3=투구
        ItemStack s = mc().player.getInventory().armor.get(3 - slot);
        return s.isEmpty() ? null : s;
    }

    @Override
    public double aimDistance(double max, boolean playersOnly) {
        MinecraftClient mc = mc();
        if (mc.player == null || mc.world == null) return -1;
        Entity self = mc.player;
        // 몸이 보는 방향 (퍼스펙티브로 카메라만 돌려도 공격은 몸 방향으로 나감)
        net.minecraft.util.math.Vec3d eye = self.getCameraPosVec(1f);
        net.minecraft.util.math.Vec3d look = self.getRotationVec(1f);
        net.minecraft.util.math.Vec3d end = eye.add(look.multiply(max));
        net.minecraft.util.math.Box area = self.getBoundingBox().stretch(look.multiply(max)).expand(1.0);
        double best = -1;
        for (Entity e : mc.world.getOtherEntities(self, area, x -> (playersOnly ? x instanceof PlayerEntity : x instanceof LivingEntity) && x.isAlive() && !x.isSpectator() && x.canHit())) {
            net.minecraft.util.math.Box b = e.getBoundingBox().expand(e.getTargetingMargin());
            double d;
            if (b.contains(eye)) {
                d = 0;
            } else {
                java.util.Optional<net.minecraft.util.math.Vec3d> hit = b.raycast(eye, end);
                if (hit.isEmpty()) continue;
                d = eye.distanceTo(hit.get());
            }
            if (best < 0 || d < best) best = d;
        }
        if (best < 0) return -1;
        // 사이에 블록이 있으면 못 침
        net.minecraft.util.hit.BlockHitResult block = mc.world.raycast(new net.minecraft.world.RaycastContext(eye, end,
                net.minecraft.world.RaycastContext.ShapeType.OUTLINE, net.minecraft.world.RaycastContext.FluidHandling.NONE, self));
        if (block.getType() != net.minecraft.util.hit.HitResult.Type.MISS && eye.distanceTo(block.getPos()) < best) return -1;
        return best;
    }

    @Override
    public Object slot(int i) {
        if (mc().player == null) return null;
        ItemStack s = mc().player.getInventory().getStack(i);
        return s.isEmpty() ? null : s;
    }

    @Override
    public Object mainHand() {
        ItemStack s = mc().player.getMainHandStack();
        return s.isEmpty() ? null : s;
    }

    @Override
    public int damage(Object stack) {
        return ((ItemStack) stack).getDamage();
    }

    @Override
    public int maxDamage(Object stack) {
        ItemStack s = (ItemStack) stack;
        return s.isDamageable() ? s.getMaxDamage() : 0;
    }

    @Override
    public int count(Object stack) {
        return ((ItemStack) stack).getCount();
    }

    @Override
    public List<String> effects() {
        List<String> out = new ArrayList<>();
        for (StatusEffectInstance e : mc().player.getStatusEffects()) {
            String name = e.getEffectType().getName().getString();
            out.add(OptiCore.effectLine(name, e.getAmplifier(), e.isInfinite() ? -1 : e.getDuration()));
        }
        return out;
    }

    @Override
    public List<Object> effectTypes() {
        List<Object> out = new ArrayList<>();
        for (StatusEffectInstance e : mc().player.getStatusEffects()) out.add(e.getEffectType());
        return out;
    }

    @Override
    public String itemId(Object stack) {
        return stack instanceof net.minecraft.item.ItemStack s && !s.isEmpty() ? Registries.ITEM.getId(s.getItem()).getPath() : null;
    }

    @Override
    public void alertSound(float pitch) {
        mc().getSoundManager().play(net.minecraft.client.sound.PositionedSoundInstance.master(net.minecraft.sound.SoundEvents.BLOCK_NOTE_BLOCK_PLING, pitch));
    }

    // ---------------- PvP ----------------

    @Override
    public float health() {
        return mc().player.getHealth();
    }

    @Override
    public float maxHealth() {
        return mc().player.getMaxHealth();
    }

    @Override
    public int hurtTime() {
        return mc().player.hurtTime;
    }

    @Override
    public boolean entity(int id, Target out) {
        MinecraftClient mc = mc();
        if (mc.world == null) return false;
        Entity e = mc.world.getEntityById(id);
        if (!(e instanceof LivingEntity le) || le.isRemoved()) return false;
        out.alive = le.isAlive();
        out.name = le.getName().getString();
        out.health = le.getHealth();
        out.maxHealth = le.getMaxHealth();
        out.hurtTime = le.hurtTime;
        out.distance = mc.player.distanceTo(le);
        out.player = le instanceof PlayerEntity;
        return true;
    }

    private Map<String, Integer> invCache = new HashMap<>();
    private long invAt;

    @Override
    public Map<String, Integer> inventory() {
        long now = System.currentTimeMillis();
        if (now - invAt < 250) return invCache; // 매 프레임 세지 않도록 0.25초마다
        invAt = now;
        Map<String, Integer> m = new HashMap<>();
        PlayerInventory inv = mc().player.getInventory();
        for (int i = 0; i < inv.size(); i++) {
            ItemStack s = inv.getStack(i);
            if (s.isEmpty()) continue;
            m.merge(Registries.ITEM.getId(s.getItem()).getPath(), s.getCount(), Integer::sum);
        }
        invCache = m;
        return m;
    }

    @Override
    public int food() {
        return mc().player.getHungerManager().getFoodLevel();
    }

    @Override
    public float saturation() {
        return mc().player.getHungerManager().getSaturationLevel();
    }

    @Override
    public String server() {
        ServerInfo si = mc().getCurrentServerEntry();
        return si == null ? null : si.address;
    }

    @Override
    public boolean firstPerson() {
        return mc().options.getPerspective().isFirstPerson();
    }

    @Override
    public float attackCooldown() {
        return mc().player.getAttackCooldownProgress(0f);
    }


    @Override
    public double attackRange() {
        return mc().interactionManager != null && mc().interactionManager.hasExtendedReach() ? 6.0 : 3.0;
    }

    @Override
    public long worldTime() {
        MinecraftClient mc = mc();
        return mc.world == null ? -1 : mc.world.getTimeOfDay();
    }

    @Override
    public int blockLight() {
        MinecraftClient mc = mc();
        return mc.world == null ? -1 : mc.world.getLightLevel(LightType.BLOCK, mc.player.getBlockPos());
    }

    @Override
    public String dimension() {
        MinecraftClient mc = mc();
        return mc.world == null ? null : mc.world.getRegistryKey().getValue().getPath();
    }
}
