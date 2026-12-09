package eu.hexasis.baseline.central.stores;

import java.util.Locale;

final class NicknameSimilarity {
	private NicknameSimilarity() {
	}

	static boolean isAtLeastNinetyPercentSimilar(String firstNickname, String secondNickname) {
		int[] first = normalize(firstNickname);
		int[] second = normalize(secondNickname);
		int longestLength = Math.max(first.length, second.length);
		if (longestLength == 0) {
			return true;
		}
		return editDistance(first, second) <= longestLength / 10;
	}

	private static int[] normalize(String nickname) {
		return nickname.toLowerCase(Locale.ROOT).codePoints()
				.map(NicknameSimilarity::canonicalCharacter)
				.toArray();
	}

	private static int canonicalCharacter(int character) {
		return switch (Character.toLowerCase(character)) {
			case '0', 'o' -> 'o';
			case '1', 'i', 'l' -> 'i';
			case '2', 'z' -> 'z';
			case '5', 's' -> 's';
			case '8', 'b' -> 'b';
			default -> Character.toLowerCase(character);
		};
	}

	private static int editDistance(int[] first, int[] second) {
		if (first.length < second.length) {
			int[] shorter = first;
			first = second;
			second = shorter;
		}

		int[] previousDistances = new int[second.length + 1];
		for (int index = 0; index <= second.length; index++) {
			previousDistances[index] = index;
		}

		for (int firstIndex = 1; firstIndex <= first.length; firstIndex++) {
			int[] currentDistances = new int[second.length + 1];
			currentDistances[0] = firstIndex;
			for (int secondIndex = 1; secondIndex <= second.length; secondIndex++) {
				int substitutionCost = first[firstIndex - 1] == second[secondIndex - 1] ? 0 : 1;
				currentDistances[secondIndex] = Math.min(
						Math.min(currentDistances[secondIndex - 1] + 1, previousDistances[secondIndex] + 1),
						previousDistances[secondIndex - 1] + substitutionCost);
			}
			previousDistances = currentDistances;
		}
		return previousDistances[second.length];
	}
}