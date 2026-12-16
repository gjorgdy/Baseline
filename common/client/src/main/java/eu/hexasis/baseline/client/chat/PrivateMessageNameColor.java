package eu.hexasis.baseline.client.chat;

public final class PrivateMessageNameColor {
	private static final double MAX_SATURATION = 0.66;
	private static final double MAX_LIGHTNESS = 0.66;

	private PrivateMessageNameColor() {
	}

	public static int limitSaturationAndLightness(int rgb) {
		double red = ((rgb >> 16) & 0xFF) / 255.0;
		double green = ((rgb >> 8) & 0xFF) / 255.0;
		double blue = (rgb & 0xFF) / 255.0;
		double maximum = Math.max(red, Math.max(green, blue));
		double minimum = Math.min(red, Math.min(green, blue));
		double lightness = (maximum + minimum) / 2.0;
		double delta = maximum - minimum;
		double hue = 0.0;
		double saturation = 0.0;

		if (delta != 0.0) {
			saturation = delta / (1.0 - Math.abs(2.0 * lightness - 1.0));
			if (maximum == red) {
				hue = ((green - blue) / delta) % 6.0;
			} else if (maximum == green) {
				hue = (blue - red) / delta + 2.0;
			} else {
				hue = (red - green) / delta + 4.0;
			}
			hue /= 6.0;
			if (hue < 0.0) {
				hue += 1.0;
			}
		}

		saturation = Math.min(saturation, MAX_SATURATION);
		lightness = Math.min(lightness, MAX_LIGHTNESS);
		double chroma = (1.0 - Math.abs(2.0 * lightness - 1.0)) * saturation;
		double hueSection = hue * 6.0;
		double secondComponent = chroma * (1.0 - Math.abs(hueSection % 2.0 - 1.0));
		double redComponent;
		double greenComponent;
		double blueComponent;
		if (hueSection < 1.0) {
			redComponent = chroma;
			greenComponent = secondComponent;
			blueComponent = 0.0;
		} else if (hueSection < 2.0) {
			redComponent = secondComponent;
			greenComponent = chroma;
			blueComponent = 0.0;
		} else if (hueSection < 3.0) {
			redComponent = 0.0;
			greenComponent = chroma;
			blueComponent = secondComponent;
		} else if (hueSection < 4.0) {
			redComponent = 0.0;
			greenComponent = secondComponent;
			blueComponent = chroma;
		} else if (hueSection < 5.0) {
			redComponent = secondComponent;
			greenComponent = 0.0;
			blueComponent = chroma;
		} else {
			redComponent = chroma;
			greenComponent = 0.0;
			blueComponent = secondComponent;
		}

		double lightnessOffset = lightness - chroma / 2.0;
		return (toColorChannel(redComponent + lightnessOffset) << 16)
				| (toColorChannel(greenComponent + lightnessOffset) << 8)
				| toColorChannel(blueComponent + lightnessOffset);
	}

	private static int toColorChannel(double component) {
		return (int) Math.round(component * 255.0);
	}
}