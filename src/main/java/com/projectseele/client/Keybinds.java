package com.projectseele.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** Pilot keybinds, registered in ClientEvents. */
public final class Keybinds
{
    public static final String CATEGORY = "key.categories.projectseele";
    public static final KeyMapping EVA_DASH = new KeyMapping(
            "key.projectseele.eva_dash", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CATEGORY);
    public static final KeyMapping COMMAND_RADIO = new KeyMapping(
            "key.projectseele.command_radio", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_O, CATEGORY);

    public static final KeyMapping CYCLE_WEAPON = new KeyMapping(
            "key.projectseele.cycle_weapon", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    public static final KeyMapping TOGGLE_AT_FIELD = new KeyMapping(
            "key.projectseele.toggle_at_field", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);
    public static final KeyMapping EXIT_EVA = new KeyMapping(
            "key.projectseele.exit_eva", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);
    public static final KeyMapping TOGGLE_PRONE = new KeyMapping(
            "key.projectseele.toggle_prone", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY);
    public static final KeyMapping UN_EYE_LASER=new KeyMapping("key.projectseele.un_eye_laser",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_K,CATEGORY);
    public static final KeyMapping UN_FLIGHT=new KeyMapping("key.projectseele.un_flight",InputConstants.Type.KEYSYM,GLFW.GLFW_KEY_F,CATEGORY);
    // Evade and roll in the field. Until R64 the same key also called a launch off from the cage and the
    // catapult; the key's id is the old one, so that a player's own binding of it is kept.
    public static final KeyMapping CANCEL_LAUNCH = new KeyMapping(
            "key.projectseele.cancel_launch", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_C, CATEGORY);
    // Takes the eject warning down (PlugEjectConfirmR64). Until R64 this key was the pilot's own launch release,
    // a test aid: launches are released by the operation now.
    public static final KeyMapping EJECT_CANCEL = new KeyMapping(
            "key.projectseele.eject_cancel", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_X, CATEGORY);
    /** R66: tap to plug the umbilical into the nearest free socket in reach, hold to jettison it. */
    public static final KeyMapping UMBILICAL = new KeyMapping(
            "key.projectseele.umbilical", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY);
    /** R66: show or hide the plug's launch board (PlugLaunchBoardR66); kept in the client config. I, as B is Xaero's new waypoint in the pack. */
    public static final KeyMapping LAUNCH_BOARD = new KeyMapping(
            "key.projectseele.launch_board", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, CATEGORY);
    /** Toggle the synchronized Commander Ikari thinking pose while seated. */
    public static final KeyMapping COMMANDER_POSE = new KeyMapping(
            "key.projectseele.commander_pose", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY);
    /** Raise the Beta Capsule and gradually transform into Ultraman. */
    public static final KeyMapping ULTRAMAN_TRANSFORM = new KeyMapping(
            "key.projectseele.ultraman_transform", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_J, CATEGORY);

    private Keybinds() {}
}
