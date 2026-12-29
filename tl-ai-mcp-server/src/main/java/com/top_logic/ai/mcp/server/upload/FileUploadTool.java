/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.upload;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.base.discovery.DiscoveryContext;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.upload.UploadSupport;

/**
 * The tool that gives a client of the MCP endpoint a one-time address to send a file to.
 *
 * <p>
 * A model cannot pass a file to a tool: it would have to write its content. It asks for an address
 * here, its client sends the file there over HTTP, and the model passes the identifier of the file to
 * the tool.
 * </p>
 *
 * <p>
 * The tool belongs to the MCP server and not to the tools of the application, because the agents
 * running in the application have no file system to send a file from. The module's configuration
 * names it among the {@link ToolRegistryService#getEndpointTools() endpoint tools}, so that a tool
 * access policy can name it.
 * </p>
 *
 * @see FileUploads
 */
public final class FileUploadTool {

	/** The name of {@link #prepareUpload(String, ToolContext)}. */
	public static final String PREPARE_UPLOAD = "prepareUpload";

	/**
	 * Issues an address for one file.
	 *
	 * @param fileName
	 *        The name of the file, also as a path.
	 * @param context
	 *        The context of the run.
	 * @return The identifier of the file and the command sending it.
	 */
	@ToolMethod(name = PREPARE_UPLOAD, description = "Prepares sending ONE file from your computer to this"
		+ " application. Use it when a tool needs a file, e.g. to set a file attribute of an object. Never"
		+ " pass the content of a file to a tool. The answer contains the id of the file and a one-time"
		+ " address: send the file there with the curl command of the answer (HTTP PUT, the body is the file"
		+ " itself), then pass the id to the tool that needs the file. Call this tool once for each file.",
		mode = ToolMode.DATA_WRITE, group = ToolGroups.DATA_WRITE, marking = AnswerMarking.NONE,
		commitMessage = "prepareUploadMessage")
	public ToolResult prepareUpload(
			@P("Name of the file with its extension, e.g. 'invoice.pdf'. The extension decides the type of the"
				+ " file.") String fileName,
			ToolContext context) {
		String name = UploadFileName.of(fileName);
		if (name == null) {
			return ToolResult.failure("'fileName' must be the name of a file with at most "
				+ UploadFileName.MAX_LENGTH + " characters, e.g. 'invoice.pdf'.");
		}
		// Only the running service publishes the tool.
		FileUploads uploads = MCPServerService.getInstance().getFileUploads();
		Person owner = context.security().principal().account();
		FileUploads.Issued issued = uploads.issue(owner, name);
		uploads.scheduleCleanUp();

		String id = ReadFilter.idOf(issued.file());
		String address = DiscoveryContext.current().url(issued.path());
		long limit = UploadSupport.maxUploadSize();
		return ToolResult.of("Upload prepared for the file " + name + ".\n"
			+ "\n"
			+ "Id of the file: " + id + "\n"
			+ "Send the file with this command; replace the file name by the path of the file if it is in another"
			+ " directory:\n"
			+ "\n"
			+ "curl -g -T " + shellQuoted(fileArgument(name)) + " " + shellQuoted(address) + "\n"
			+ "\n"
			+ "Maximum size: " + (limit > 0 ? UploadSupport.sizeLabel(limit) + " (" + limit + " bytes)" : "unlimited")
			+ "\n"
			+ "The address takes one file and is valid for " + duration(uploads.addressValidity()) + ". Keep it secret."
			+ "\n"
			+ "After the upload, pass the id " + id + " to the tool that needs the file. The id is valid for "
			+ duration(uploads.fileValidity()) + " from now, also for several calls.");
	}

	/**
	 * The commit message of {@link #prepareUpload(String, ToolContext)}.
	 */
	@CalledByReflection
	ResKey prepareUploadMessage(String fileName, ToolContext context) {
		String name = UploadFileName.of(fileName);
		return name == null ? null : I18NConstants.TX_UPLOAD_PREPARED__NAME.fill(name);
	}

	private static String duration(long millis) {
		return MillisFormat.INSTANCE.getSpecification(Long.valueOf(millis));
	}

	/**
	 * The given file name as argument of <code>curl -T</code>, which takes a <code>-</code> for the
	 * standard input.
	 */
	private static String fileArgument(String name) {
		return name.startsWith("-") ? "./" + name : name;
	}

	/** The given text as one literal argument of a POSIX shell. */
	static String shellQuoted(String text) {
		return "'" + text.replace("'", "'\\''") + "'";
	}

}
