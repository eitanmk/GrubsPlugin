package com.selfequalsthis.grubsplugin.module.wirelessredstone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Locale;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class SignLabelTest {

	@ParameterizedTest
	@CsvSource({"[WRt],TRANSMITTER", "[WRr],RECEIVER", "[WRri],INVERTED_RECEIVER",
			"[wrt],TRANSMITTER", "[WRR],RECEIVER", "' [wrRI]  ',INVERTED_RECEIVER"})
	void readsRole(final String line, final SignRole role) {
		assertEquals(Optional.of(new SignLabel(role, "door")), SignLabel.read(line, "door"));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "WRt", "[WRx]", "[WRt] door", "[WR t]", "Welcome"})
	void ignoresOtherSigns(final String line) {
		assertEquals(Optional.empty(), SignLabel.read(line, "door"));
		assertEquals(Optional.empty(), SignLabel.read(line, ""));
		assertEquals(Optional.empty(), SignLabel.read(line, "@door"));
	}

	@Test
	void keepsChannelAsTypedWithoutSpacesAround() {
		assertEquals("Front  Door", SignLabel.read("[WRt]", "  Front  Door ").orElseThrow().channel());
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "   ", "@door", "  @door"})
	void rejectsChannelName(final String channel) {
		assertThrows(IllegalArgumentException.class, () -> SignLabel.read("[WRt]", channel));
	}

	@Test
	void allowsAtSignLaterInTheName() {
		assertEquals("a@b", SignLabel.read("[WRt]", "a@b").orElseThrow().channel());
	}

	@Test
	void channelIgnoresCaseAndSpacesAroundButNotTheWorld() {
		final ChannelKey key = new ChannelKey("minecraft:overworld", "Front Door");
		assertEquals(key, new ChannelKey("minecraft:overworld", " front DOOR "));
		assertNotEquals(key, new ChannelKey("minecraft:overworld", "frontdoor"));
		assertNotEquals(key, new ChannelKey("minecraft:the_nether", "Front Door"));
	}

	@Test
	void ignoresCaseTheSameWayInEveryLanguage() {
		final Locale original = Locale.getDefault();
		try {
			Locale.setDefault(Locale.forLanguageTag("tr")); // where the lower case of I is not i
			assertEquals(new ChannelKey("minecraft:overworld", "lift"), new ChannelKey("minecraft:overworld", "LIFT"));
			assertEquals(SignRole.INVERTED_RECEIVER, SignRole.fromLabel("[WRRI]").orElseThrow());
		} finally {
			Locale.setDefault(original);
		}
	}
}
