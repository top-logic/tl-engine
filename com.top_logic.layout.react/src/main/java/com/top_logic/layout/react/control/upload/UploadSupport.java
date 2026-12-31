/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.upload;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import jakarta.servlet.http.Part;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.scan.UploadSecurityService;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.DefaultDisplayContext;
import com.top_logic.layout.form.values.edit.editor.AcceptedTypesChecker;
import com.top_logic.layout.form.values.edit.editor.I18NConstants;
import com.top_logic.layout.provider.label.FileSizeLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.ErrorSink;
import com.top_logic.layout.react.control.ReactCommandTarget;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.data.DataObject;

/**
 * Helpers shared by {@link UploadHandler} controls for turning multipart upload {@link Part}s into
 * {@link BinaryData}.
 */
public class UploadSupport {

	/**
	 * The failures of the {@link #upload(ReactCommandTarget, UploadArguments) upload} the current
	 * thread is handling, {@code null} while it handles none.
	 */
	private static final ThreadLocal<List<RuntimeException>> FAILURES = new ThreadLocal<>();

	/** The multipart field name used for uploaded files. */
	public static final String FILE_PART = "file";

	/**
	 * State key under which an {@link UploadHandler} control publishes its
	 * {@link UploadHandler#maxUploadSize() size limit of one file} to its client component, which
	 * refuses a selection holding a larger file before transmitting it.
	 *
	 * <p>
	 * A value of <code>0</code> means that there is no limit.
	 * </p>
	 */
	public static final String MAX_UPLOAD_SIZE = "maxUploadSize";

	/**
	 * State key under which an {@link UploadHandler} control publishes the message of its last
	 * failed upload to its client component, <code>null</code> after a successful upload.
	 */
	public static final String ERROR = "error";

	/**
	 * The {@link UploadConfig#getMaxUploadSize() configured} maximum size of each uploaded file in
	 * bytes, <code>0</code> if uploads are unlimited.
	 */
	public static long maxUploadSize() {
		UploadConfig config = ApplicationConfig.getInstance().getConfig(UploadConfig.class);
		if (config == null) {
			config = TypedConfiguration.newConfigItem(UploadConfig.class);
		}
		return config.getMaxUploadSize();
	}

	/**
	 * The size limit of one uploaded file for a field with the given limit of its own, capped by the
	 * application-wide {@link #maxUploadSize()}.
	 *
	 * <p>
	 * A limit of <code>0</code> or less means no limit, so where only one of both limits is set it
	 * is the one that applies, and where both are set the smaller one does.
	 * </p>
	 *
	 * @param fieldLimit
	 *        The maximum size in bytes of one file the field accepts, e.g. from the
	 *        {@link com.top_logic.model.annotate.TLMaxUploadSize} annotation of its attribute;
	 *        <code>0</code> for none.
	 * @return The maximum size in bytes of one file the field accepts, <code>0</code> if it is
	 *         unlimited.
	 */
	public static long effectiveMaxUploadSize(long fieldLimit) {
		return effectiveMaxUploadSize(fieldLimit, maxUploadSize());
	}

	/**
	 * The smaller of two size limits, where a limit of <code>0</code> or less means no limit.
	 *
	 * @param fieldLimit
	 *        The limit of the field, <code>0</code> for none.
	 * @param globalLimit
	 *        The application-wide limit, <code>0</code> for none.
	 * @return The limit that applies, <code>0</code> if neither limits the size.
	 *
	 * @see #effectiveMaxUploadSize(long)
	 */
	public static long effectiveMaxUploadSize(long fieldLimit, long globalLimit) {
		if (fieldLimit <= 0) {
			return Math.max(globalLimit, 0);
		}
		if (globalLimit <= 0) {
			return fieldLimit;
		}
		return Math.min(fieldLimit, globalLimit);
	}

	/**
	 * State key under which an {@link UploadHandler} control publishes the file types its file
	 * picker offers, in the form of {@link #acceptAttribute(String)}.
	 */
	public static final String ACCEPT = "accept";

	/**
	 * The value of the HTML <code>accept</code> attribute of a file input for the given accepted
	 * file types.
	 *
	 * <p>
	 * The accepted types are given as a comma separated list of MIME types like
	 * <code>image/*</code> or <code>image/jpeg</code> and file patterns like <code>*.xml</code>, the
	 * form the <code>accepted-types</code> annotation of a binary attribute uses. A file input
	 * expects a file extension as <code>.xml</code>, so a pattern loses its wildcard. A pattern
	 * accepting every file (see {@link AcceptedTypesChecker#acceptsAll(Collection)}) filters
	 * nothing. The MIME types come first, as the {@link AcceptedTypesChecker} of an upload field lists them.
	 * </p>
	 *
	 * @param acceptedTypes
	 *        The accepted file types, or <code>null</code> to accept every file.
	 * @return The <code>accept</code> attribute value, <code>null</code> if every file is accepted.
	 *
	 * @see AcceptedTypesChecker
	 */
	public static String acceptAttribute(String acceptedTypes) {
		Set<String> types = acceptedTypes(acceptedTypes);
		if (AcceptedTypesChecker.acceptsAll(types)) {
			return null;
		}
		Set<String> mimeTypes = new LinkedHashSet<>();
		Set<String> extensions = new LinkedHashSet<>();
		for (String type : types) {
			if (type.indexOf('/') >= 0) {
				mimeTypes.add(type);
			} else {
				extensions.add(type.replace("*", ""));
			}
		}
		List<String> result = new ArrayList<>(mimeTypes);
		result.addAll(extensions);
		return result.isEmpty() ? null : String.join(",", result);
	}

	/**
	 * Checks an uploaded file against the accepted file types.
	 *
	 * <p>
	 * The file is accepted by its name or by the content type the client declared for it, see
	 * {@link AcceptedTypesChecker#acceptsFile(BinaryData)}.
	 * </p>
	 *
	 * @param acceptedTypes
	 *        Comma separated list of MIME types like <code>image/jpeg</code>, MIME patterns like
	 *        <code>image/*</code>, file patterns like <code>*.xml</code> and file extensions like
	 *        <code>.xml</code>. Every file is accepted, if the list is <code>null</code> or empty or
	 *        contains a pattern {@link AcceptedTypesChecker#acceptsAll(Collection) accepting every
	 *        file}.
	 * @param file
	 *        The uploaded file.
	 * @return The message for the user naming the refused file and the accepted types,
	 *         <code>null</code> if the file is accepted.
	 */
	public static ResKey checkAccepted(String acceptedTypes, BinaryData file) {
		Set<String> types = acceptedTypes(acceptedTypes);
		if (types.isEmpty() || AcceptedTypesChecker.acceptsAll(types)
			|| new AcceptedTypesChecker(types).acceptsFile(file)) {
			return null;
		}
		return I18NConstants.ILLEGAL_FILE_TYPE__FILENAME__ALLOWED_TYPES.fill(file.getName(),
			String.join(", ", AcceptedTypesChecker.typeNames(types)));
	}

	/**
	 * Checks files of which only the content types are known against the accepted file types.
	 *
	 * @param acceptedTypes
	 *        The accepted file types, see {@link #checkAccepted(String, BinaryData)}.
	 * @param contentTypes
	 *        The content types the client declares for the files, the empty string for a file whose
	 *        type is unknown.
	 * @return The message for the user naming the accepted types, if none of the files can be of an
	 *         accepted type, see {@link AcceptedTypesChecker#mayAcceptContentType(String)};
	 *         <code>null</code> otherwise.
	 */
	public static ResKey checkAcceptedTypes(String acceptedTypes, Collection<String> contentTypes) {
		Set<String> types = acceptedTypes(acceptedTypes);
		if (contentTypes.isEmpty() || types.isEmpty() || AcceptedTypesChecker.acceptsAll(types)) {
			return null;
		}
		AcceptedTypesChecker checker = new AcceptedTypesChecker(types);
		if (contentTypes.stream().anyMatch(checker::mayAcceptContentType)) {
			return null;
		}
		return com.top_logic.layout.react.I18NConstants.ERROR_FILE_TYPE_NOT_ACCEPTED__TYPES
			.fill(String.join(", ", AcceptedTypesChecker.typeNames(types)));
	}

	/**
	 * Checks the number of files uploaded at once.
	 *
	 * @param multiple
	 *        Whether several files are accepted.
	 * @param count
	 *        The number of files.
	 * @return The message for the user, <code>null</code> if the number of files is accepted.
	 */
	public static ResKey checkCount(boolean multiple, int count) {
		return multiple || count <= 1 ? null
			: com.top_logic.layout.react.I18NConstants.ERROR_SINGLE_FILE_EXPECTED__COUNT.fill(count);
	}

	/**
	 * Reports a file that could not be processed: the summary names the file, the reasons are listed
	 * below it as details. The failure is {@link #addFailure(RuntimeException) noted}.
	 *
	 * @param sink
	 *        Where the message is shown.
	 * @param file
	 *        The file.
	 * @param failure
	 *        Why it was not processed.
	 */
	public static void reportFailure(ErrorSink sink, BinaryData file, RuntimeException failure) {
		ResKey title = com.top_logic.layout.react.I18NConstants.ERROR_UPLOAD_FAILED__FILE.fill(file.getName());
		CommandErrors.report(sink, title, failure, "Upload of '" + file.getName() + "'", UploadSupport.class);
		addFailure(CommandErrors.error(title, failure));
	}

	/**
	 * Notes that a file of the running upload was refused or failed, after the user was told.
	 *
	 * <p>
	 * An {@link UploadHandler} that tells the user about a failure by itself instead of throwing it
	 * calls this, so that {@link #upload(ReactCommandTarget, UploadArguments)} fails. In an upload from
	 * the browser, this does nothing.
	 * </p>
	 *
	 * @param failure
	 *        What went wrong.
	 */
	public static void addFailure(RuntimeException failure) {
		List<RuntimeException> failures = FAILURES.get();
		if (failures != null) {
			failures.add(failure);
		}
	}

	/**
	 * Shows the given reason an upload is refused with in the {@link #ERROR} state of a control, and
	 * {@link #addFailure(RuntimeException) notes} the failure.
	 *
	 * @param state
	 *        Sets a value of the state of the control.
	 * @param reason
	 *        Why the upload is refused or failed.
	 */
	public static void showFailure(BiConsumer<String, Object> state, ResKey reason) {
		state.accept(ERROR, Resources.getInstance().getString(reason));
		addFailure(new TopLogicException(reason));
	}

	/**
	 * The trimmed entries of the given comma separated list in their order, empty for
	 * <code>null</code>.
	 */
	private static Set<String> acceptedTypes(String acceptedTypes) {
		Set<String> result = new LinkedHashSet<>();
		StringServices.addStringsToCollection(acceptedTypes, ',', result);
		return result;
	}

	/**
	 * The first of the given parts whose size exceeds the {@link UploadHandler#maxUploadSize() limit}
	 * of the given handler, <code>null</code> if all of them stay within it.
	 */
	public static Part oversizedPart(UploadHandler handler, Collection<Part> parts) {
		long limit = handler.maxUploadSize();
		if (limit > 0) {
			for (Part part : parts) {
				if (part.getSize() > limit) {
					return part;
				}
			}
		}
		return null;
	}

	/**
	 * The message telling the user that a file exceeds the given size limit in bytes.
	 */
	public static ResKey tooLarge(long limit) {
		return com.top_logic.layout.react.I18NConstants.ERROR_UPLOAD_TOO_LARGE__LIMIT.fill(sizeLabel(limit));
	}

	/**
	 * Hands an upload that no servlet container has received to its handler, checked like one from
	 * the browser: each file must pass the {@link UploadSecurityService} and stay within the
	 * {@link UploadHandler#maxUploadSize() size limit}.
	 *
	 * <p>
	 * A refusal and a failure of the handler are shown in the window of the handler, as for an upload
	 * from the browser, and are thrown to the caller. This includes a file that is refused while the
	 * others are processed: after all files are through, the call fails naming each such file. Only a
	 * file that waits for an answer of the user is not waited for.
	 * </p>
	 *
	 * @param target
	 *        The control or {@link FileRequest} taking the files, an {@link UploadHandler}.
	 * @param arguments
	 *        The files and texts to upload. Objects are named by the ids the handler displays them
	 *        under.
	 * @return See {@link UploadHandler#handleUpload(DisplayContext, Collection)}.
	 */
	public static DataObject upload(ReactCommandTarget target, UploadArguments arguments) {
		List<RuntimeException> failures = new ArrayList<>();
		List<RuntimeException> outer = FAILURES.get();
		FAILURES.set(failures);
		DataObject result = null;
		try {
			result = handleUpload(target, arguments);
		} catch (RuntimeException ex) {
			CommandErrors.report(CommandErrors.errorSink(target), ex, "Upload on " + target.getClass().getName(),
				UploadSupport.class);
			failures.add(ex);
		} finally {
			if (outer == null) {
				FAILURES.remove();
			} else {
				FAILURES.set(outer);
			}
		}
		if (!failures.isEmpty()) {
			throw joined(failures);
		}
		return result;
	}

	private static DataObject handleUpload(ReactCommandTarget target, UploadArguments arguments) {
		UploadHandler handler = (UploadHandler) target;
		for (UploadedFile file : arguments.getFiles()) {
			ResKey refusal = UploadSecurityService.checkUpload(file.getContent());
			if (refusal != null) {
				throw new TopLogicException(refusal);
			}
		}
		List<Part> parts = UploadParts.toParts(arguments);
		if (oversizedPart(handler, parts) != null) {
			throw new TopLogicException(tooLarge(handler.maxUploadSize()));
		}
		return handleUpload(target, DefaultDisplayContext.getDisplayContext(), parts);
	}

	/**
	 * Hands received parts to the given target.
	 *
	 * <p>
	 * An upload that is refused because of unsaved changes asks the user about them, as a command
	 * does; the upload then counts as handled.
	 * </p>
	 *
	 * @param target
	 *        The control or {@link FileRequest} taking the files, an {@link UploadHandler}.
	 * @param context
	 *        See {@link UploadHandler#handleUpload(DisplayContext, Collection)}.
	 * @param parts
	 *        See {@link UploadHandler#handleUpload(DisplayContext, Collection)}.
	 * @return See {@link UploadHandler#handleUpload(DisplayContext, Collection)}, <code>null</code>
	 *         if the user is asked first.
	 */
	public static DataObject handleUpload(ReactCommandTarget target, DisplayContext context,
			Collection<Part> parts) {
		try {
			return ((UploadHandler) target).handleUpload(context, parts);
		} catch (ChannelVetoException ex) {
			ReactContext reactContext = target.getReactContext();
			if (reactContext == null) {
				throw ex;
			}
			DirtyConfirmDialogControl.openDialog(reactContext, ex);
			return null;
		}
	}

	/**
	 * The given failures as one: the only one itself, several with their messages as details.
	 */
	private static RuntimeException joined(List<RuntimeException> failures) {
		if (failures.size() == 1) {
			return failures.get(0);
		}
		List<ResKey> details = failures.stream().flatMap(failure -> CommandErrors.messages(failure).stream()).toList();
		TopLogicException result = CommandErrors.error(
			com.top_logic.layout.react.I18NConstants.ERROR_UPLOADS_FAILED__COUNT.fill(failures.size()), details);
		failures.forEach(result::addSuppressed);
		return result;
	}

	/**
	 * A human-readable rendering of the given number of bytes, e.g. <code>"50 MB"</code>.
	 */
	public static String sizeLabel(long size) {
		return FileSizeLabelProvider.INSTANCE.getLabel(Long.valueOf(size));
	}

	/**
	 * Reads a single uploaded {@link Part} into an in-memory {@link BinaryData}, defaulting the
	 * content type and file name when the client did not provide them.
	 */
	public static BinaryData toBinaryData(Part part) throws IOException {
		byte[] fileData = part.getInputStream().readAllBytes();
		String contentType = part.getContentType();
		if (contentType == null) {
			contentType = "application/octet-stream";
		}
		String fileName = part.getSubmittedFileName();
		if (fileName == null) {
			fileName = "upload.bin";
		}
		return BinaryDataFactory.createBinaryData(fileData, contentType, fileName);
	}

	/**
	 * Reads every {@value #FILE_PART} part of a multipart upload into {@link BinaryData}, preserving
	 * the client's order.
	 */
	public static List<BinaryData> toBinaryData(Collection<Part> parts) throws IOException {
		List<BinaryData> result = new ArrayList<>();
		for (Part part : parts) {
			if (FILE_PART.equals(part.getName())) {
				result.add(toBinaryData(part));
			}
		}
		return result;
	}
}
