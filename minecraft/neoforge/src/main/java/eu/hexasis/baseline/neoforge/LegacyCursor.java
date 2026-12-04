package eu.hexasis.baseline.neoforge;

import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

public final class LegacyCursor {
	private static long pointingHandCursor;
	private static long activeWindow;
	private static boolean pointingHandSelected;
	private static boolean cursorSelectionInitialized;

	private LegacyCursor() {
	}

	public static void setPointingHand(boolean pointingHand) {
		long window = Minecraft.getInstance().getWindow().getWindow();
		if (pointingHand && pointingHandCursor == 0L) {
			pointingHandCursor = GLFW.glfwCreateStandardCursor(GLFW.GLFW_HAND_CURSOR);
		}
		if (window != activeWindow || !cursorSelectionInitialized || pointingHand != pointingHandSelected) {
			GLFW.glfwSetCursor(window, pointingHand ? pointingHandCursor : 0L);
			activeWindow = window;
			pointingHandSelected = pointingHand;
			cursorSelectionInitialized = true;
		}
	}
}