/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.upload;

import java.io.IOError;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.authentication.PlainTextErrorResponse;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.LimitedInputStream;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.FileBasedBinaryData;
import com.top_logic.basic.io.binary.scan.UploadSecurityService;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.servlet.CacheControlFilter;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.TopLogicServlet;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonWriter;

/**
 * Takes the file a client sends to an address of {@link FileUploads}: a {@link #PUT} or
 * {@link #POST} whose body is the file.
 *
 * <p>
 * The secret in the path is the authentication of the request. There is neither a login nor a
 * session, so the servlet stands beside the MCP endpoint and not below it, where a credential is
 * required. The file is stored in the context of the account the address was issued to.
 * </p>
 *
 * <p>
 * An address that does not exist, has expired or was used is answered alike, and before the body is
 * read. Every other refusal stores nothing and leaves the address usable.
 * </p>
 *
 * <p>
 * The path of a request contains the secret. It must get neither into the log nor into an error page,
 * so this servlet answers every failure itself instead of leaving it to the servlet container.
 * </p>
 */
public class FileUploadServlet extends HttpServlet {

	/** The HTTP method <code>curl -T</code> sends a file with. */
	public static final String PUT = "PUT";

	/** The HTTP method some clients send a file with. */
	public static final String POST = "POST";

	/** The response header listing the accepted methods. */
	public static final String ALLOW_HEADER = "Allow";

	/** Value of {@link #ALLOW_HEADER}. */
	public static final String ALLOWED_METHODS = PUT + ", " + POST;

	/** Value of the header {@link CacheControlFilter#CACHE_CONTROL_HEADER} of every answer. */
	public static final String NO_STORE = "no-store";

	/** The content type of the answer to a stored file, an {@link UploadedFile}. */
	public static final String JSON_UTF8 = "application/json; charset=UTF-8";

	/** The content type of a form with files, whose body is not the file itself. */
	private static final String FORM_CONTENT_TYPE = "multipart/form-data";

	@Override
	protected void service(HttpServletRequest req, HttpServletResponse resp) {
		resp.setHeader(CacheControlFilter.CACHE_CONTROL_HEADER, NO_STORE);
		try {
			UploadedFile stored = upload(req, resp);
			answer(resp, HttpServletResponse.SC_OK, JSON_UTF8, json(stored));
		} catch (Refusal ex) {
			Logger.info("Refused an uploaded file with status " + ex.status() + ": " + text(ex.reason()),
				FileUploadServlet.class);
			refuse(resp, ex.status(), ex.reason());
		} catch (RuntimeException | Error ex) {
			Logger.error("Storing an uploaded file failed.", ex, FileUploadServlet.class);
			refuse(resp, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, I18NConstants.ERROR_UPLOAD_FAILED);
		}
	}

	private UploadedFile upload(HttpServletRequest req, HttpServletResponse resp) throws Refusal {
		MCPServerService service = MCPServerService.getInstance();
		if (service == null) {
			throw new Refusal(HttpServletResponse.SC_SERVICE_UNAVAILABLE, I18NConstants.ERROR_UPLOAD_UNAVAILABLE);
		}
		if (!PUT.equals(req.getMethod()) && !POST.equals(req.getMethod())) {
			resp.setHeader(ALLOW_HEADER, ALLOWED_METHODS);
			throw new Refusal(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
				I18NConstants.ERROR_UPLOAD_METHOD__ALLOWED.fill(ALLOWED_METHODS));
		}
		FileUploads uploads = service.getFileUploads();
		String secret = secret(req);
		Target target = ThreadContext.<Target, RuntimeException, RuntimeException> inSystemContext(
			FileUploadServlet.class, () -> {
				AgentFile file = uploads.find(secret);
				return file == null ? null : new Target(file.getOwner(), file.getName());
			});
		if (target == null) {
			throw unknownAddress();
		}
		String contentType = req.getContentType();
		if (contentType != null
			&& contentType.regionMatches(true, 0, FORM_CONTENT_TYPE, 0, FORM_CONTENT_TYPE.length())) {
			throw new Refusal(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE, I18NConstants.ERROR_UPLOAD_FORM);
		}

		BinaryData content = receive(req, target.fileName());
		try {
			UploadedFile result = TLContextManager.<UploadedFile, Refusal, RuntimeException> inPersonContext(
				target.owner(), req.getServletContext(), req, resp, () -> store(uploads, secret, content));
			uploads.scheduleCleanUp();
			return result;
		} finally {
			// The database has a copy.
			delete(content);
		}
	}

	private static UploadedFile store(FileUploads uploads, String secret, BinaryData content) throws Refusal {
		ResKey rejection = UploadSecurityService.checkUpload(content);
		if (rejection != null) {
			throw new Refusal(TopLogicServlet.SC_UNPROCESSABLE_CONTENT,
				I18NConstants.ERROR_UPLOAD_REJECTED__REASON.fill(rejection));
		}
		AgentFile file = uploads.store(secret, content);
		if (file == null) {
			throw unknownAddress();
		}
		UploadedFile result = UploadedFile.create()
			.setId(ReadFilter.idOf(file))
			.setName(content.getName())
			.setSize(content.getSize());
		Logger.info("Stored the uploaded file " + result.getId() + " with " + result.getSize() + " bytes.",
			FileUploadServlet.class);
		return result;
	}

	/**
	 * What an upload needs of the {@link AgentFile} it is for, read before the body arrives.
	 */
	private record Target(Person owner, String fileName) {
		// Pure value.
	}

	private static String secret(HttpServletRequest req) {
		String path = req.getPathInfo();
		return path == null || path.isEmpty() ? "" : path.substring(1);
	}

	private static Refusal unknownAddress() {
		return new Refusal(HttpServletResponse.SC_NOT_FOUND, I18NConstants.ERROR_UPLOAD_ADDRESS_INVALID);
	}

	/**
	 * Writes the body of the request to a temporary file, which the caller has to
	 * {@link #delete(BinaryData) delete}.
	 */
	private static BinaryData receive(HttpServletRequest req, String fileName) throws Refusal {
		long limit = UploadSupport.maxUploadSize();
		long announced = req.getContentLengthLong();
		if (limit > 0 && announced > limit) {
			throw tooLarge(limit);
		}

		BinaryData content;
		Body body = null;
		try {
			// One byte more than allowed tells a file of the maximum size from a larger one.
			body = new Body(req.getInputStream(), limit > 0 ? limit + 1 : Long.MAX_VALUE);
			content = BinaryDataFactory.createFileBasedBinaryData(body,
				MimeTypesModule.getInstance().getMimeType(fileName), fileName);
		} catch (IOException ex) {
			if (body != null && !body.isBroken()) {
				Logger.error("Writing an uploaded file to the temporary directory failed.", ex,
					FileUploadServlet.class);
				throw new Refusal(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, I18NConstants.ERROR_UPLOAD_FAILED);
			}
			throw incomplete();
		}

		Refusal refusal = limit > 0 && content.getSize() > limit ? tooLarge(limit)
			: content.getSize() < announced ? incomplete()
			: null;
		if (refusal != null) {
			delete(content);
			throw refusal;
		}
		return content;
	}

	private static Refusal tooLarge(long limit) {
		return new Refusal(HttpServletResponse.SC_REQUEST_ENTITY_TOO_LARGE,
			I18NConstants.ERROR_UPLOAD_TOO_LARGE__LIMIT_BYTES.fill(UploadSupport.sizeLabel(limit), Long.toString(limit)));
	}

	private static Refusal incomplete() {
		return new Refusal(HttpServletResponse.SC_BAD_REQUEST, I18NConstants.ERROR_UPLOAD_INCOMPLETE);
	}

	private static void delete(BinaryData content) {
		if (content instanceof FileBasedBinaryData temporary) {
			try {
				Files.deleteIfExists(temporary.getFile().toPath());
			} catch (IOException ex) {
				Logger.warn("Could not delete the temporary file of an upload.", ex, FileUploadServlet.class);
			}
		}
	}

	private static void refuse(HttpServletResponse resp, int status, ResKey reason) {
		answer(resp, status, PlainTextErrorResponse.PLAIN_TEXT_UTF8, text(reason));
	}

	private static void answer(HttpServletResponse resp, int status, String contentType, String text) {
		byte[] body = (text + "\n").getBytes(StandardCharsets.UTF_8);
		resp.setStatus(status);
		resp.setContentType(contentType);
		resp.setContentLength(body.length);
		try {
			resp.getOutputStream().write(body);
			resp.flushBuffer();
		} catch (IOException ex) {
			// Left to the servlet container, it would be logged with the path of the request.
			Logger.info("The client of an upload did not wait for the answer.", FileUploadServlet.class);
		}
	}

	/** The given message in the language of the other answers of the MCP server outside a tool call. */
	private static String text(ResKey message) {
		return Resources.getLogInstance().getString(message);
	}

	private static String json(UploadedFile file) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			file.writeTo(json);
		} catch (IOException ex) {
			throw new IOError(ex);
		}
		return buffer.toString();
	}

	/**
	 * The body of a request, which tells a failed transfer from a failure to write it down.
	 */
	private static final class Body extends LimitedInputStream {

		private boolean _broken;

		Body(InputStream in, long limit) {
			super(in, limit);
		}

		/** Whether reading the body failed. */
		boolean isBroken() {
			return _broken;
		}

		@Override
		public int read() throws IOException {
			try {
				return super.read();
			} catch (IOException ex) {
				_broken = true;
				throw ex;
			}
		}

		@Override
		public int read(byte[] b, int off, int len) throws IOException {
			try {
				return super.read(b, off, len);
			} catch (IOException ex) {
				_broken = true;
				throw ex;
			}
		}
	}

	/**
	 * The reason an upload stores nothing, and the status it is answered with.
	 */
	private static final class Refusal extends Exception {

		private final int _status;

		private final ResKey _reason;

		Refusal(int status, ResKey reason) {
			super("Upload refused with status " + status);
			_status = status;
			_reason = reason;
		}

		int status() {
			return _status;
		}

		ResKey reason() {
			return _reason;
		}
	}

}
