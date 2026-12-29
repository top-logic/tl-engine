/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.upload;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.servlet.http.Part;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.control.CommandFailures;
import test.com.top_logic.layout.react.control.TextPart;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.basic.DummyDisplayContext;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ForwardingReactContext;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactCommandAnswer;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.control.upload.FileRequest;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the {@link FileRequest}: a command asks the user for files, which arrive - or not - after the
 * command has been answered.
 */
public class TestFileRequest extends TestCase {

	private static final FileChooserDisplay CHOOSER = FileChooserDisplay.of(".pdf", true);

	private final SSEUpdateQueue _queue = new SSEUpdateQueue();

	private final List<HTMLFragment> _warnings = new ArrayList<>();

	private final List<String> _received = new ArrayList<>();

	private final ReactContext _context = new ForwardingReactContext(
		new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"))) {
		@Override
		public ErrorSink getErrorSink() {
			return new ErrorSink() {
				@Override
				public void showError(HTMLFragment content) {
					fail("No error expected.");
				}

				@Override
				public void showWarning(HTMLFragment content) {
					_warnings.add(content);
				}

				@Override
				public void showInfo(HTMLFragment content) {
					fail("No info expected.");
				}
			};
		}
	};

	/** The files uploaded for a request are received once, in their order. */
	public void testUpload() {
		FileRequest request = open();
		assertSame("The client addresses the request by its ID.", request, _queue.getControl(request.getID()));
		assertFalse("A request displays nothing.", _queue.hasControls());

		upload(request, "a.pdf", "b.pdf");

		assertEquals(List.of("a.pdf", "b.pdf"), _received);
		assertNull("The request is served.", _queue.getControl(request.getID()));
	}

	/** A cancelled choice leaves nothing behind. */
	public void testCancel() {
		FileRequest request = open();

		request.executeClientCommand(FileRequest.CMD_CANCEL, Map.of());

		assertNull(_queue.getControl(request.getID()));
		assertEquals(List.of(), _received);
		assertEquals("The user knows about cancelling.", 0, _warnings.size());
	}

	/** A file chooser the browser refused to open is reported to the user. */
	public void testBlockedChooser() {
		FileRequest request = open();

		request.executeClientCommand(FileRequest.CMD_CANCEL, Map.of(FileRequest.ARG_BLOCKED, Boolean.TRUE));

		assertNull(_queue.getControl(request.getID()));
		assertEquals(1, _warnings.size());
	}

	/** Without a browser waiting for the answer, asking for files fails instead of doing nothing. */
	public void testWithoutClientCommand() {
		assertEquals(I18NConstants.ERROR_FILE_REQUEST_WITHOUT_USER,
			CommandFailures.failure(this::request).getErrorKey());
	}

	/** A command failing after it has asked for files leaves no request behind. */
	public void testDiscarded() {
		try (FileRequest.Collector collector = new FileRequest.Collector()) {
			request();
			String id = collector.getRequest().getID();
			collector.discard();

			assertNull(collector.getRequest());
			assertNull(_queue.getControl(id));
		}
	}

	/** The client opens one file chooser for a command: the last one asked for. */
	public void testSecondRequestOfACommand() {
		try (FileRequest.Collector collector = new FileRequest.Collector()) {
			request();
			FileRequest first = collector.getRequest();
			request();

			assertNotSame(first, collector.getRequest());
			assertNull(_queue.getControl(first.getID()));
		}
	}

	/** Requests a client never answers do not pile up. */
	public void testOldestIsDropped() {
		List<FileRequest> requests = new ArrayList<>();
		for (int n = 0; n <= SSEUpdateQueue.MAX_FILE_REQUESTS; n++) {
			requests.add(open());
		}

		assertNull(_queue.getControl(requests.get(0).getID()));
		assertNotNull(_queue.getControl(requests.get(1).getID()));
	}

	/** Reloading the page ends its requests. */
	public void testReload() {
		FileRequest request = open();

		_queue.beginPage();

		assertNull(_queue.getControl(request.getID()));
	}

	/** The files are received in the surroundings the command was executed in. */
	public void testSurroundings() {
		FileRequest request;
		try (FileRequest.Collector collector = new FileRequest.Collector()) {
			FileRequest.runIn(processing -> {
				_received.add("before");
				processing.accept(() -> _received.add("settled"));
			}, this::request);
			request = collector.getRequest();
		}

		upload(request, "a.pdf");

		assertEquals(List.of("before", "a.pdf", "settled"), _received);
	}

	/** The answer of the command tells the client what to choose and where to upload it. */
	public void testAnswer() {
		FileRequest request = open();

		String answer = ReactCommandAnswer.success(null, request);

		assertTrue(answer, answer.contains("\"" + ReactCommandAnswer.FIELD_FILE_REQUEST + "\":{"));
		assertTrue(answer, answer.contains("\"id\":\"" + request.getID() + "\""));
		assertTrue(answer, answer.contains("\"accept\":\".pdf\""));
		assertTrue(answer, answer.contains("\"multiple\":true"));
		assertFalse("Most commands ask for nothing.",
			ReactCommandAnswer.success(null).contains(ReactCommandAnswer.FIELD_FILE_REQUEST));
	}

	private FileRequest open() {
		try (FileRequest.Collector collector = new FileRequest.Collector()) {
			request();
			return collector.getRequest();
		}
	}

	private void request() {
		FileRequest.open(_context, CHOOSER, (files, onSettled) -> {
			files.stream().map(BinaryData::getName).forEach(_received::add);
			onSettled.run();
		});
	}

	private static void upload(FileRequest request, String... names) {
		request.handleUpload(new DummyDisplayContext(),
			Stream.of(names).<Part> map(name -> new TextPart(UploadSupport.FILE_PART, name, "content")).toList());
	}

	/** The test suite. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestFileRequest.class,
			ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
