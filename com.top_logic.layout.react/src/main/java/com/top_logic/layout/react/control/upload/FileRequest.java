/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import de.haumacher.msgbuf.data.DataObject;
import jakarta.servlet.http.Part;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.util.error.TopLogicException;

/**
 * The files a command asks the user for, whichever element of the page has triggered the command.
 *
 * <p>
 * A command uploading files {@link #open(ReactContext, FileChooserDisplay, Receiver) opens} a request
 * when it is executed. The answer to the client command executing it carries the {@link #getID() ID}
 * of the request, and the client uploads the files the user picks to that ID, or
 * {@link #CMD_CANCEL cancels} the request. The request is addressed on its own: the element the
 * command was chosen from - the entry of a menu - may be gone when the files arrive.
 * </p>
 *
 * <p>
 * A request is served once. A window keeps at most {@link SSEUpdateQueue#MAX_FILE_REQUESTS} open
 * requests.
 * </p>
 */
public final class FileRequest implements ReactCommandTarget, UploadHandler {

	/** The command the client sends when it uploads no files for a request. */
	public static final String CMD_CANCEL = "cancel";

	/**
	 * Argument of {@link #CMD_CANCEL}: {@code true} if the browser refused to open the file chooser,
	 * because the command was not triggered by the user.
	 */
	public static final String ARG_BLOCKED = "blocked";

	/** The command currently collecting the request it opens. */
	private static final ThreadLocal<Collector> CURRENT = new ThreadLocal<>();

	/**
	 * Processes the files picked by the user.
	 */
	@FunctionalInterface
	public interface Receiver {

		/**
		 * Processes the given files.
		 *
		 * @param files
		 *        The uploaded files, never empty.
		 * @param onSettled
		 *        To be run once the last file is settled. Not run if the files are refused with an
		 *        exception.
		 */
		void receive(List<BinaryData> files, Runnable onSettled);
	}

	/**
	 * Establishes the surroundings a command was executed in once more when its files arrive.
	 */
	@FunctionalInterface
	public interface Surroundings {

		/**
		 * Runs the given processing.
		 *
		 * @param processing
		 *        Processes the files. Is given what to run once the files are settled, which may be
		 *        after the call.
		 */
		void run(Consumer<Runnable> processing);
	}

	/**
	 * Collects the {@link FileRequest} opened while a client command is executed.
	 */
	public static final class Collector implements AutoCloseable {

		private final Collector _outer = CURRENT.get();

		private FileRequest _request;

		private Surroundings _surroundings;

		private final String _opener;

		/**
		 * Creates a {@link Collector} for a command whose opener needs not be known.
		 *
		 * @see #Collector(String)
		 */
		public Collector() {
			this(null);
		}

		/**
		 * Creates a {@link Collector} for the commands the current thread executes until it is
		 * {@link #close() closed}.
		 *
		 * @param opener
		 *        See {@link FileRequest#getOpener()}.
		 */
		public Collector(String opener) {
			_opener = opener;
			CURRENT.set(this);
		}

		/**
		 * The request to be served by the client, {@code null} if the command has opened none.
		 */
		public FileRequest getRequest() {
			return _request;
		}

		/**
		 * Withdraws the request, for a command that has failed after opening it.
		 */
		public void discard() {
			if (_request != null) {
				_request.release();
				_request = null;
			}
		}

		@Override
		public void close() {
			if (_outer == null) {
				CURRENT.remove();
			} else {
				CURRENT.set(_outer);
			}
		}
	}

	private final ReactContext _context;

	private final SSEUpdateQueue _queue;

	private final String _id;

	private final FileChooserDisplay _chooser;

	private final Receiver _receiver;

	private final Surroundings _surroundings;

	private final String _opener;

	private FileRequest(ReactContext context, FileChooserDisplay chooser, Receiver receiver,
			Surroundings surroundings, String opener) {
		_context = context;
		_queue = context.getSSEQueue();
		_id = _queue.allocateId();
		_chooser = chooser;
		_receiver = receiver;
		_surroundings = surroundings;
		_opener = opener;
	}

	/**
	 * Asks the user for files, as the effect of the command currently being executed.
	 *
	 * @param context
	 *        The context of the window the command is executed in.
	 * @param chooser
	 *        What the file chooser offers.
	 * @param receiver
	 *        Processes the files. The offer of the chooser is a help for the user only; the receiver
	 *        checks the files.
	 * @throws TopLogicException
	 *         If nobody can serve the request. The browser of the user serves the request of a
	 *         client command, an agent or a replayed script the one of a command it dispatches
	 *         through the headless interface, see
	 *         {@link com.top_logic.layout.react.scripting.ScriptingSession#FILE_REQUEST}. There is
	 *         nobody to serve one of a background job.
	 */
	public static void open(ReactContext context, FileChooserDisplay chooser, Receiver receiver) {
		Collector collector = CURRENT.get();
		if (collector == null) {
			throw new TopLogicException(I18NConstants.ERROR_FILE_REQUEST_WITHOUT_USER);
		}
		// The client opens a single file chooser per command.
		collector.discard();
		FileRequest request = new FileRequest(context, chooser, receiver, collector._surroundings, collector._opener);
		request._queue.openFileRequest(request);
		collector._request = request;
	}

	/**
	 * Executes a command in surroundings that no longer exist when the files it asks for arrive - the
	 * target of a menu, say, that is closed as soon as one of its entries is chosen.
	 *
	 * @param surroundings
	 *        Establishes the surroundings once more for processing the files.
	 * @param command
	 *        Executes the command.
	 */
	public static void runIn(Surroundings surroundings, Runnable command) {
		Collector collector = CURRENT.get();
		if (collector == null) {
			command.run();
			return;
		}
		Surroundings before = collector._surroundings;
		collector._surroundings = surroundings;
		try {
			command.run();
		} finally {
			collector._surroundings = before;
		}
	}

	@Override
	public String getID() {
		return _id;
	}

	@Override
	public ReactContext getReactContext() {
		return _context;
	}

	/**
	 * The semantic address of the control whose command opened this request, <code>null</code> if
	 * it is not known.
	 *
	 * <p>
	 * The address is known for a command that is recorded, and for one dispatched through the
	 * headless interface. It identifies the request in another session, where it has another
	 * {@link #getID() ID}.
	 * </p>
	 */
	public String getOpener() {
		return _opener;
	}

	/**
	 * What the file chooser offers.
	 */
	public FileChooserDisplay getChooser() {
		return _chooser;
	}

	/**
	 * Ends this request: it takes no files any more.
	 */
	private void release() {
		_queue.closeFileRequest(this);
	}

	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		release();
		List<BinaryData> files;
		try {
			files = UploadSupport.toBinaryData(parts);
		} catch (IOException ex) {
			throw new UncheckedIOException("Reading the uploaded files failed.", ex);
		}
		if (files.isEmpty()) {
			return null;
		}
		if (_surroundings == null) {
			_receiver.receive(files, () -> {
				// Nothing to follow.
			});
		} else {
			_surroundings.run(onSettled -> _receiver.receive(files, onSettled));
		}
		return null;
	}

	@Override
	public Class<? extends UploadArguments> uploadArgumentsType() {
		return FileRequestUploadArguments.class;
	}

	@Override
	public void recordUpload(UploadArguments arguments) {
		((FileRequestUploadArguments) arguments).setOpenedBy(_opener);
	}

	@Override
	public DataObject executeCommand(String commandName, Map<String, Object> arguments) {
		if (!CMD_CANCEL.equals(commandName)) {
			throw new IllegalArgumentException("No such command of a file request: " + commandName);
		}
		release();
		if (Boolean.TRUE.equals(arguments.get(ARG_BLOCKED))) {
			showWarning(I18NConstants.ERROR_FILE_CHOOSER_BLOCKED);
		}
		return null;
	}

	private void showWarning(ResKey message) {
		ErrorSink sink = _context.getErrorSink();
		if (sink != null) {
			sink.showWarning(Fragments.message(message));
		}
	}

}
