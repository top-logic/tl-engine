/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.dnd;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Part;

import test.com.top_logic.layout.react.control.TextPart;
import test.com.top_logic.layout.view.command.ArgumentsProbe;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.json.JSON;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.dnd.DropPlaceArguments;
import com.top_logic.layout.react.control.dnd.DropSupport;
import com.top_logic.layout.react.control.dnd.DropZone;
import com.top_logic.layout.react.control.dnd.FileDropProbeArguments;
import com.top_logic.layout.react.control.upload.UploadSupport;

/**
 * What the client does with files dragged from outside the browser over a control, for tests.
 */
public class FileDrops {

	/** The state of the given control as the client gets it. */
	public static Map<?, ?> state(ReactControl control) {
		String json = control.stateAsJSON();
		try {
			return (Map<?, ?>) JSON.fromString(json);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Not the JSON state of a control: " + json, ex);
		}
	}

	/** The operations the given control announces for files, {@code null} for none at all. */
	public static List<?> offers(ReactControl control) {
		return (List<?>) state(control).get(DropSupport.FILE_DROPS);
	}

	/**
	 * The verdict on files of the given types hovering the item with the given client-side key,
	 * {@code null} for a place beside the items.
	 */
	public static Map<?, ?> probeAt(ReactControl control, String key, DropZone zone, String... types) {
		Map<?, ?> before = (Map<?, ?>) state(control).get(DropSupport.FILE_DROP_VERDICTS);
		int probes = before == null ? 0 : before.size();
		String id = "p" + probes;
		Map<String, Object> arguments = new HashMap<>();
		if (key != null) {
			arguments.put(DropPlaceArguments.TARGET_KEY, key);
		}
		arguments.put(DropPlaceArguments.ZONE, zone.wireName());
		arguments.put(FileDropProbeArguments.DRAG, "drag");
		arguments.put(FileDropProbeArguments.PROBE, id);
		arguments.put(FileDropProbeArguments.TYPES, List.of(types));
		control.executeClientCommand(DropSupport.CMD_FILE_DROP_PROBE, arguments);
		Map<?, ?> verdicts = (Map<?, ?>) state(control).get(DropSupport.FILE_DROP_VERDICTS);
		assertEquals("The verdicts of a drag accumulate.", probes + 1, verdicts.size());
		return (Map<?, ?>) verdicts.get(id);
	}

	/** The verdict on files of the given types hovering the given control as a whole. */
	public static Map<?, ?> probeWhole(ReactControl control, String... types) {
		return probeAt(control, null, DropZone.NONE, types);
	}

	/** Drops files of the given names on the item with the given client-side key. */
	public static void dropAt(ReactControl control, String key, DropZone zone, String... names) {
		List<Part> parts = new ArrayList<>();
		if (key != null) {
			parts.add(new TextPart(DropPlaceArguments.TARGET_KEY, null, key));
		}
		parts.add(new TextPart(DropPlaceArguments.ZONE, null, zone.wireName()));
		for (String name : names) {
			parts.add(new TextPart(UploadSupport.FILE_PART, name, "content"));
		}
		((UploadHandler) control).handleUpload(new DummyDisplayContext(), parts);
	}

	/** Drops files of the given names on the given control as a whole. */
	public static void dropWhole(ReactControl control, String... names) {
		dropAt(control, null, DropZone.NONE, names);
	}

	/** Checks that the given verdict accepts the files. */
	public static void assertAccepted(Map<?, ?> verdict) {
		assertEquals(Boolean.TRUE, verdict.get(DropSupport.VERDICT_ACCEPTED));
	}

	/** Checks that the given verdict leaves the files to an enclosing target. */
	public static void assertNotOffered(Map<?, ?> verdict) {
		assertEquals(Boolean.FALSE, verdict.get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(Boolean.TRUE, verdict.get(DropSupport.VERDICT_NOT_OFFERED));
	}

	/** Checks that the given verdict refuses the files with the given reason. */
	public static void assertRefusal(String reason, Map<?, ?> verdict) {
		assertEquals(Boolean.FALSE, verdict.get(DropSupport.VERDICT_ACCEPTED));
		assertEquals(reason, verdict.get(DropSupport.VERDICT_REASON));
		assertFalse(verdict.containsKey(DropSupport.VERDICT_NOT_OFFERED));
	}

	/** The names of the files the {@link ArgumentsProbe} was run with. */
	public static List<String> processed() {
		return ArgumentsProbe.SEEN.stream().map(arguments -> ((BinaryData) arguments.value()).getName()).toList();
	}

}
