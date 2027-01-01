package com.selfequalsthis.grubsplugin.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

class DialogMenuTest {

	@Test
	void writesButtonsAndEscapesText() {
		final DialogMenu menu = new DialogMenu("A \"title\"", "back\\slash",
				List.of(new DialogMenu.Button("One", "/cast one"), new DialogMenu.Button("Two", "/say \"hi\"")));
		assertEquals("{type:\"minecraft:multi_action\",title:\"A \\\"title\\\"\""
				+ ",body:{type:\"minecraft:plain_message\",contents:\"back\\\\slash\"}"
				+ ",columns:1,actions:["
				+ "{label:\"One\",action:{type:\"minecraft:run_command\",command:\"/cast one\"}},"
				+ "{label:\"Two\",action:{type:\"minecraft:run_command\",command:\"/say \\\"hi\\\"\"}}"
				+ "],exit_action:{label:\"Close\"}}", menu.toSnbt());
	}

	@Test
	void needsAButton() {
		assertThrows(IllegalArgumentException.class, () -> new DialogMenu("Title", "Text", List.of()));
	}
}
