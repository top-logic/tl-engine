/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.upload;

import static junit.framework.Assert.*;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Part;

import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.react.control.InteractionWithoutSession;

import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataPart;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ComputationEx2;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommand;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.ReactCommands;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.control.upload.UploadedFile;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.scripting.ScriptingSession;
import com.top_logic.util.error.TopLogicException;

/**
 * Records an upload the way the browser sends it and replays the recorded step, for the tests of
 * controls taking files.
 */
public final class UploadRecording {

	private UploadRecording() {
		// Static utility.
	}

	/**
	 * Records the given upload through the {@link ScriptRecorder} within an interaction, without
	 * handling it.
	 *
	 * @param root
	 *        The root control of the window the files are uploaded in.
	 * @param target
	 *        The {@link UploadHandler} the files are sent to.
	 * @param parts
	 *        The parts as the client sends them.
	 * @return The recorded step.
	 */
	public static UploadArguments record(ReactControl root, ReactCommandTarget target, List<? extends Part> parts) {
		ScriptRecorder recorder = new ScriptRecorder();
		recorder.start();
		try {
			Collection<Part> handled = new InteractionWithoutSession().runWithContext(
				(ComputationEx2<Collection<Part>, IOException, RuntimeException>) () -> recorder
					.captureUpload(root, target, List.copyOf(parts)));
			assertEquals("The handler gets all parts.", parts.size(), handled.size());
		} catch (IOException ex) {
			throw new AssertionError(ex);
		}
		List<ReactCommand> steps = recorder.steps();
		assertEquals("The upload must be recorded: " + steps, 1, steps.size());
		ReactCommand step = steps.get(0);
		assertEquals(UploadArguments.COMMAND_NAME, step.getName());
		return (UploadArguments) step;
	}

	/**
	 * Replays the given step in the window with the given root control, from its wire form: the
	 * arguments as JSON text, in which the files are embedded.
	 *
	 * @return The failure of the replay, {@code null} if it succeeded.
	 */
	public static TopLogicException replay(ReactControl root, ReactCommand step) {
		Map<String, Object> arguments = arguments(JSON.toString(ReactCommands.arguments(step)));
		return CommandFailures.outcome(() -> new InteractionWithoutSession().runWithContext(
			() -> ScriptingSession.forRoot(root).replay(step.getAddress(), step.getName(), arguments)));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> arguments(String json) {
		try {
			return (Map<String, Object>) JSON.fromString(json);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("Arguments are no JSON: " + json, ex);
		}
	}

	/**
	 * The arguments of an upload of the given files as an agent writes them.
	 */
	public static Map<String, Object> filesArgument(UploadArguments step) {
		return Map.of(UploadArguments.FILES, ReactCommands.arguments(step).get(UploadArguments.FILES));
	}

	/**
	 * A part transmitting a file.
	 */
	public static Part file(String name, String contentType, byte[] content) {
		return new FilePart(name, contentType, content);
	}

	/** The names of the files of the given step. */
	public static List<String> names(UploadArguments step) {
		return step.getFiles().stream().map(UploadedFile::getContent).map(data -> data.getName()).toList();
	}

	/** A part of binary content. */
	private static final class FilePart extends BinaryDataPart {

		private final String _name;

		private final String _contentType;

		FilePart(String name, String contentType, byte[] content) {
			super(null, BinaryDataFactory.createBinaryData(content, contentType, name));
			_name = name;
			_contentType = contentType;
		}

		@Override
		public String getName() {
			return UploadSupport.FILE_PART;
		}

		@Override
		public String getSubmittedFileName() {
			return _name;
		}

		@Override
		public String getContentType() {
			return _contentType;
		}
	}

}
