package com.projectseele.world;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.projectseele.entity.UmbilicalRulesR66;
import net.minecraft.core.BlockPos;

/**
 * Run with AllChecks: the Yashima gun draws on the national grid through the position, not on the shooter's umbilical
 * (owner 2026-12-02, "甚至接着电山顶的阳电子炮也不能发射，而且eva的脐带电源应该和阳电子炮没什么关系才对").
 *
 * The 12-01 playtest: the launch exit plugged Unit-01 into the Yashima exit socket by its landing, the Unit walked to
 * the gun on that cable (the HUD said external power), and the gun wanted the cable in one of its own three sockets,
 * which a station never moves a plugged Unit to. The gun never charged through three of Ramiel's beams.
 */
public final class YashimaGunPowerR66Test
{
    private static final Path JAVA = Path.of("src/main/java/com/projectseele");
    private static int checks;

    private static void check(boolean value, String why)
    {
        checks++;
        if (!value) throw new AssertionError(why);
    }

    public static void main(String[] args) throws Exception
    {
        // The rule: three switches closed and the sockets standing; nothing about the shooter.
        check(TvYashimaDirectorR50.gunPowerBlocker(3, 3, true).isEmpty(), "grid closed and sockets there: the gun has its power");
        check(TvYashimaDirectorR50.gunPowerBlocker(2, 3, true).contains("全国电网"), "a switch open: the grid is named");
        check(TvYashimaDirectorR50.gunPowerBlocker(0, 3, false).contains("全国电网"), "the grid first");
        check(TvYashimaDirectorR50.gunPowerBlocker(3, 3, false).contains("插座离线"), "then the sockets");
        var rule = TvYashimaDirectorR50.class.getDeclaredMethod("gunPowerBlocker", int.class, int.class, boolean.class);
        check(rule.getParameterCount() == 3, "the rule takes no Unit, so its cable cannot enter it");

        // Why it bit: the Yashima exit socket by Unit-01's landing (tv_encounter_sites_r45.json landings, the world's
        // sockets at z -1544) is inside the launch exit's reach, so the Unit leaves the exit plugged in, and not into
        // one of the gun's three sockets.
        BlockPos exitSocket = new BlockPos(-1250, 175, -1544);
        double landingX = -1250, landingZ = -1520.724;
        double toExit = Math.hypot(exitSocket.getX() + .5 - landingX, exitSocket.getZ() + .5 - landingZ);
        check(toExit < UmbilicalRulesR66.LAUNCH_REACH, "the launch exit plugs Unit-01 in at its landing: " + toExit);
        List<BlockPos> gunSockets = List.of(new BlockPos(-1305, 187, -1374), new BlockPos(-1305, 187, -1369), new BlockPos(-1305, 187, -1364));
        check(!gunSockets.contains(exitSocket), "and that socket is not one of the gun's");
        check(TvYashimaDirectorR50.socketsR65(1, gunSockets, List.of()) == gunSockets, "the gun's sockets are the station's for Unit-01");

        String director = Files.readString(JAVA.resolve("world/TvYashimaDirectorR50.java"), StandardCharsets.UTF_8).replace("\r\n", "\n");
        String blocker = body(director, "public static String cannonBlocker(EvaUnit01Entity eva)");
        check(blocker.contains("gunPowerBlocker(level,plan)"), "the gun's blocker asks the gun's own power");
        check(!blocker.contains("isUmbilicalConnected") && !blocker.contains("getUmbilicalAnchor"), "and not the shooter's cable");
        check(!director.contains("内置电池不能给屋岛炮充能"), "the 'connect Unit-01 to the position' refusal is gone");
        String services = body(director, "private static void services(");
        check(services.contains("gunPowerBlocker(level,plan).isEmpty()") && !services.contains("isUmbilicalConnected")
                && !services.contains("getUmbilicalAnchor"), "the reload and cooling after a shot run on the position's power alone");
        String power = body(director, "public static int[] powerR64(");
        check(power.contains("gunPowerBlocker(grid,plan.grid().size(),pylons).isEmpty()") && !power.contains("isUmbilicalConnected"),
                "the sight's third lamp is the gun's feed, not the shooter's cable");

        String packet = Files.readString(JAVA.resolve("network/ClientboundCannonServiceR64.java"), StandardCharsets.UTF_8);
        check(packet.contains("boolean pylons, boolean feed, boolean permitted") && !packet.contains("umbilical"), "the packet says feed");
        String sight = Files.readString(JAVA.resolve("client/cockpit/PlugCannonSightR64.java"), StandardCharsets.UTF_8);
        check(sight.contains("lamp(font, g, \"cable\", told.feed()") && sight.contains("told.pylons() && told.feed()"), "and the sight reads it");
        String zh = Files.readString(Path.of("src/main/resources/assets/projectseele/lang/zh_cn.json"), StandardCharsets.UTF_8);
        check(zh.contains("\"hud.projectseele.sight.cable\": \"炮供电\"") && !zh.contains("\"hud.projectseele.sight.cable\": \"脐带缆\""),
                "the lamp is called the gun's feed, not the umbilical");

        // Charging the Yashima gun no longer costs the Unit's battery (+1 a tick for a carried gun stays).
        String eva = Files.readString(JAVA.resolve("entity/EvaUnit01Entity.java"), StandardCharsets.UTF_8).replace("\r\n", "\n");
        String gun = body(eva, "boolean gunActiveR66()");
        check(gun.contains("if (this.fixedCannonOperatingR52()) return false;")
                && gun.indexOf("fixedCannonOperatingR52") < gun.indexOf("getCannonCharge()"), "the fixed gun is left out of the drain first");
        check(gun.contains("this.getCannonCharge() > 0 || this.chargingHeld || this.rifleCooldown > 0"), "a carried gun still counts");

        System.out.println("YashimaGunPowerR66Test: " + checks + " checks passed.");
    }

    /** The method from its signature to its closing brace at four spaces. */
    private static String body(String source, String signature)
    {
        int at = source.indexOf(signature);
        check(at >= 0, "found " + signature);
        int end = source.indexOf("\n    }\n", at);
        return source.substring(at, end < 0 ? source.length() : end);
    }
}
