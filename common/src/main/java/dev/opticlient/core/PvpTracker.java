package dev.opticlient.core;

/**
 * 리치·콤보·타깃·PvP 기록 계산 (버전 공통).
 * - 공격하는 순간 버전 코드가 onAttack 으로 상대 id, 내 눈 위치·보는 방향, 상대 충돌 상자를 넘겨준다.
 *   리치는 "눈에서 조준선이 상대 충돌 상자에 처음 닿는 점까지 거리"다 (다른 클라이언트·서버 검사와 같은 기준).
 * - 매 틱 tick 에서 상대의 피격 애니메이션이 새로 시작됐는지 보고 "맞힘"을 판정한다.
 *   상대가 무적 시간(맞은 직후 0.5초) 중일 때 한 공격은 원래 안 들어가므로 판정·적중률에서 뺀다.
 * - 유효한 공격인데 0.7초 안에 맞지 않으면 "빗나감"으로 그 거리를 기억한다 (서버가 거부한 공격).
 * - 내가 맞으면 콤보가 0 이 되고, 3초 동안 아무도 안 맞히면 끝난다.
 */
public final class PvpTracker {
    private static final long HIT_WINDOW_MS = 700;
    private static final long COMBO_TIMEOUT_MS = 3000;
    private static final long TARGET_SHOW_MS = 6000;
    private static final long KILL_WINDOW_MS = 3000;
    private static final long VANISH_KILL_MS = 1500;

    private final Target scratch = new Target();

    private int targetId = -1;
    private long attackAt;
    private double pendingReach = -1;
    /** 아직 맞힘 판정을 못 받은 (상대가 무적이 아닐 때 한) 공격이 있는지 */
    private boolean pendingAttack;
    private int prevTargetHurt;
    private boolean prevTargetAlive;
    private int prevSelfHurt;
    private float prevSelfHealth = -1;

    private double reach = -1;
    private long reachAt;
    private double missReach = -1;
    private long missAt;
    private int combo;
    private long comboAt;
    private long targetSeenAt;
    private long hitAt;
    private long lastHitOnTarget;

    // 세션 기록 (게임을 끄거나 초기화할 때까지)
    private int kills;
    private int deaths;
    private int bestCombo;
    private int landed;
    private int attempts;

    // 마지막 사망 위치
    private boolean hasDeath;
    private double deathX, deathY, deathZ;
    private String deathDim;

    /** 마지막 타깃 정보 (TargetHud 가 그린다) */
    public final Target target = new Target();
    private boolean hasTarget;

    /**
     * 공격하는 순간 호출.
     * e = 눈 위치, l = 보는 방향(단위 벡터), box = 상대 충돌 상자.
     */
    public void onAttack(int entityId, double ex, double ey, double ez, double lx, double ly, double lz,
                         double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        if (entityId != targetId) {
            targetId = entityId;
            prevTargetHurt = 0;
            prevTargetAlive = true;
        }
        double t = rayBox(ex, ey, ez, lx, ly, lz, minX, minY, minZ, maxX, maxY, maxZ);
        // 보간 때문에 조준선이 이번 틱 상자를 살짝 비껴가면 가장 가까운 점까지 거리로 대신한다
        double d = t >= 0 ? t : reach(ex, ey, ez, minX, minY, minZ, maxX, maxY, maxZ);
        if (prevTargetHurt > 0 || !prevTargetAlive) return; // 무적 시간 중이거나 이미 죽은 상대: 원래 안 들어가므로 세지 않음
        if (pendingAttack) expire(); // 앞의 공격이 아직 판정 전이면 빗나감으로 처리
        attackAt = System.currentTimeMillis();
        pendingReach = d;
        pendingAttack = true;
        attempts++;
    }

    private void landHit(long now) {
        combo = now - comboAt <= COMBO_TIMEOUT_MS ? combo + 1 : 1;
        comboAt = now;
        bestCombo = Math.max(bestCombo, combo);
        hitAt = now;
        lastHitOnTarget = now;
        landed++;
        if (pendingReach >= 0) {
            reach = pendingReach;
            reachAt = now;
        }
        pendingAttack = false;
    }

    /** 유효한 공격이 판정 시간 안에 안 들어감 */
    private void expire() {
        missReach = pendingReach;
        missAt = System.currentTimeMillis();
        pendingAttack = false;
    }

    /** 매 틱 호출 (플레이어가 있을 때) */
    public void tick(GameInfo g) {
        long now = System.currentTimeMillis();
        int self = g.hurtTime();
        if (self > prevSelfHurt) combo = 0; // 맞으면 콤보 끊김
        prevSelfHurt = self;

        // 내 죽음: 체력이 0 이 되는 순간 위치를 기억
        float hp = g.health();
        if (prevSelfHealth > 0 && hp <= 0) {
            deaths++;
            hasDeath = true;
            deathX = g.x();
            deathY = g.y();
            deathZ = g.z();
            deathDim = g.dimension();
            combo = 0;
        }
        prevSelfHealth = hp;

        if (targetId >= 0 && g.entity(targetId, scratch)) {
            if (scratch.hurtTime > prevTargetHurt && pendingAttack && now - attackAt <= HIT_WINDOW_MS) {
                landHit(now); // 내 공격 직후 상대가 새로 맞음
            }
            boolean alive = scratch.alive && scratch.health > 0;
            if (prevTargetAlive && !alive && now - lastHitOnTarget <= KILL_WINDOW_MS) kills++;
            prevTargetAlive = alive;
            prevTargetHurt = scratch.hurtTime;
            copy(scratch, target);
            hasTarget = true;
            targetSeenAt = attackAt;
        } else if (targetId >= 0) {
            // 상대가 사라짐: 공격 직후라면 마지막 한 방으로 센다
            if (pendingAttack && now - attackAt <= HIT_WINDOW_MS && target.health > 0) landHit(now);
            // 내가 막 때린 상대가 갑자기 사라지면 (죽자마자 다시 태어나는 서버) 처치로 센다
            if (prevTargetAlive && target.health > 0 && target.health <= 6f && now - lastHitOnTarget <= VANISH_KILL_MS) kills++;
            prevTargetAlive = false;
            target.health = 0;
            prevTargetHurt = 0;
            targetId = -1;
        }
        if (pendingAttack && now - attackAt > HIT_WINDOW_MS) expire();
        if (now - comboAt > COMBO_TIMEOUT_MS) combo = 0;
    }

    public int combo() {
        return combo;
    }

    /** 마지막으로 맞힌 거리. 3초가 지나거나 없으면 -1 */
    public double reach() {
        return reach >= 0 && System.currentTimeMillis() - reachAt <= COMBO_TIMEOUT_MS ? reach : -1;
    }

    /** 마지막 맞힘 이후에 서버가 받아 주지 않은 공격의 거리 (3초 동안). 없으면 -1 */
    public double missReach() {
        long now = System.currentTimeMillis();
        return missReach >= 0 && missAt > reachAt && now - missAt <= COMBO_TIMEOUT_MS ? missReach : -1;
    }

    /** 마지막으로 맞힌 뒤 지난 시간 (ms). 맞힌 적 없으면 큰 값 */
    public long sinceHit() {
        return hitAt == 0 ? Long.MAX_VALUE : System.currentTimeMillis() - hitAt;
    }

    /** 최근(6초)에 공격한 상대가 있으면 true */
    public boolean showTarget() {
        return hasTarget && System.currentTimeMillis() - targetSeenAt <= TARGET_SHOW_MS;
    }

    public int kills() {
        return kills;
    }

    public int deaths() {
        return deaths;
    }

    public int bestCombo() {
        return bestCombo;
    }

    public int landed() {
        return landed;
    }

    public int attempts() {
        return attempts;
    }

    public boolean hasDeath() {
        return hasDeath;
    }

    public double deathX() {
        return deathX;
    }

    public double deathY() {
        return deathY;
    }

    public double deathZ() {
        return deathZ;
    }

    public String deathDim() {
        return deathDim;
    }

    /** 킬·데스·적중 기록 초기화 */
    public void resetStats() {
        kills = deaths = bestCombo = landed = attempts = 0;
    }

    /** 게임에서 나가면 초기화 (기록은 유지) */
    public void reset() {
        targetId = -1;
        combo = 0;
        reach = -1;
        missReach = -1;
        hasTarget = false;
        prevSelfHurt = 0;
        prevSelfHealth = -1;
        prevTargetHurt = 0;
        prevTargetAlive = false;
        pendingAttack = false;
    }

    private static void copy(Target a, Target b) {
        b.name = a.name;
        b.health = a.health;
        b.maxHealth = a.maxHealth;
        b.hurtTime = a.hurtTime;
        b.distance = a.distance;
        b.player = a.player;
        b.alive = a.alive;
    }

    /** 눈 위치에서 상자의 가장 가까운 점까지 거리 */
    public static double reach(double ex, double ey, double ez,
                               double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double dx = ex < minX ? minX - ex : ex > maxX ? ex - maxX : 0;
        double dy = ey < minY ? minY - ey : ey > maxY ? ey - maxY : 0;
        double dz = ez < minZ ? minZ - ez : ez > maxZ ? ez - maxZ : 0;
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    /**
     * 눈(e)에서 방향(l, 단위 벡터)으로 쏜 선이 상자에 처음 닿는 거리. 안 닿으면 -1, 눈이 상자 안이면 0.
     */
    public static double rayBox(double ex, double ey, double ez, double lx, double ly, double lz,
                                double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        double tMin = 0;
        double tMax = Double.MAX_VALUE;
        double[] o = {ex, ey, ez};
        double[] d = {lx, ly, lz};
        double[] lo = {minX, minY, minZ};
        double[] hi = {maxX, maxY, maxZ};
        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-9) {
                if (o[i] < lo[i] || o[i] > hi[i]) return -1;
                continue;
            }
            double t1 = (lo[i] - o[i]) / d[i];
            double t2 = (hi[i] - o[i]) / d[i];
            if (t1 > t2) {
                double tmp = t1;
                t1 = t2;
                t2 = tmp;
            }
            if (t1 > tMin) tMin = t1;
            if (t2 < tMax) tMax = t2;
            if (tMin > tMax) return -1;
        }
        return tMin;
    }
}
