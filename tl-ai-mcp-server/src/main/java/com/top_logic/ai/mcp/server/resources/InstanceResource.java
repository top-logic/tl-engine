/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.resources;

import java.io.IOException;
import java.io.StringWriter;
import java.util.List;
import java.util.Map;

import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpResourceContents;
import com.top_logic.ai.mcp.server.publication.McpResourceTemplateDefinition;
import com.top_logic.ai.mcp.server.util.JsonResponseBuilder;
import com.top_logic.basic.IdentifierUtil;
import com.top_logic.basic.TLID;
import com.top_logic.basic.util.ResKey;
import com.top_logic.common.json.gstream.JsonWriter;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.util.TLModelNamingConvention;
import com.top_logic.model.visit.LabelVisitor;
import com.top_logic.ai.core.representation.AgentRepresentation;
import com.top_logic.ai.core.representation.AgentRepresentations;
import com.top_logic.ai.core.representation.AgentRepresentations.Level;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.util.Resources;

/**
 * MCP resource that provides detailed information about a specific TopLogic instance by its TID.
 *
 * <p>
 * This resource retrieves an object using the efficient TopLogic API and returns the attributes the
 * calling account may read and their values as JSON. This allows AI agents to inspect specific
 * object instances and understand their current state.
 * </p>
 *
 * <p>
 * It follows the rules of the Discover right, as the tool <code>getInstance</code> does: an object
 * the account may discover is described with the attributes it may read, also when it may not read
 * the object as a whole; an object it may not discover is answered like a TID that names nothing. In
 * the value of a reference, an object the account may not discover is the placeholder
 * <code>{"_hidden": true}</code> at its place (see {@link ReadFilter#disclose(Object)}).
 * </p>
 *
 * <p>
 * Resource URI: {@code toplogic://instance/{tid}}
 * </p>
 *
 * <p>
 * The resource returns a JSON object containing:
 * </p>
 * <ul>
 * <li><code>tid</code> - The object's TID</li>
 * <li><code>type</code> - The object's type information</li>
 * <li><code>module</code> - The module containing the object's type</li>
 * <li><code>attributes</code> - A map of the readable attribute names and their values</li>
 * </ul>
 *
 * <p>
 * For an object whose type has an {@link AgentRepresentation}, the resource holds its full
 * representation as <code>representation</code> instead of its attributes and metadata, as the tool
 * <code>getInstance</code> does.
 * </p>
 *
 * @author jhu
 */
public class InstanceResource {

	/** URI pattern for the instance resource. */
	public static final String URI_PATTERN = "toplogic://instance/{tid}";

	/** Resource name. */
	private static final String NAME = "instance";

	/** The key of the {@link AgentRepresentation} of the object in the resource. */
	static final String REPRESENTATION = "representation";

	/** Resource description. */
	private static final String DESCRIPTION = "Detailed information about a TopLogic instance by its TID";

	/** MIME type for JSON content. */
	private static final String MIME_TYPE = JsonResponseBuilder.JSON_MIME_TYPE;

	/**
	 * The MCP resource template definition for retrieving instance details.
	 *
	 * @return The definition to publish.
	 */
	public static McpResourceTemplateDefinition definition() {
		return new McpResourceTemplateDefinition(URI_PATTERN, NAME, null, DESCRIPTION, MIME_TYPE, InstanceResource::read);
	}

	/**
	 * Handles requests to read the instance resource.
	 *
	 * <p>
	 * Establishes the {@link McpCaller#inRequestContext security context of the request} and delegates
	 * to {@link #read(ReadFilter, String)} with its read filter.
	 * </p>
	 *
	 * @param caller
	 *        The account the request was authenticated as.
	 * @param uri
	 *        The URI of the resource, with the TID.
	 * @return The resource content with the instance information.
	 */
	private static List<McpResourceContents> read(McpCaller caller, String uri) {
		// Read as the account this request was authenticated as, so that model access rights
		// apply. The system interaction this used to open is the engine's super-user bypass. The
		// representation of the object is TL-Script, which reads as in a tool call of the request.
		// The context is built first, before the object is looked up: a factory that refuses this
		// request must give the same answer for every TID, or the refusal tells which TIDs exist.
		McpCaller request = McpCaller.require(caller);
		try {
			return request.inRequestContext(readFilter -> read(readFilter, uri));
		} catch (RuntimeException ex) {
			return createErrorResult(uri, "Error retrieving instance: " + ex.getMessage());
		}
	}

	/**
	 * Reads the instance resource with the given URI as the given read filter allows.
	 *
	 * <p>
	 * Must be called in the context of the account the read filter belongs to.
	 * </p>
	 *
	 * @param readFilter
	 *        What the calling account may see.
	 * @param uri
	 *        The URI of the resource, with the TID.
	 * @return The resource content with the instance information, or an error message.
	 */
	static List<McpResourceContents> read(ReadFilter readFilter, String uri) {
		String tid = extractTidFromUri(uri);
		if (tid == null) {
			return createErrorResult(uri, "Invalid instance URI: missing TID parameter");
		}
		return readInstance(readFilter, tid, uri);
	}

	/**
	 * Extracts the TID from the instance resource URI.
	 *
	 * @param uri The resource URI in the format "toplogic://instance/{tid}"
	 * @return The extracted TID, or null if the URI format is invalid
	 */
	private static String extractTidFromUri(String uri) {
		String prefix = "toplogic://instance/";
		if (!uri.startsWith(prefix)) {
			return null;
		}
		return uri.substring(prefix.length());
	}

	/**
	 * Reads instance information from the TopLogic knowledge base.
	 *
	 * <p>
	 * This method must be called within a TopLogic thread context (see {@link #read(McpCaller, String)}).
	 * </p>
	 *
	 * @param readFilter What the calling account may see
	 * @param tid The TopLogic identifier of the object to retrieve
	 * @param uri The URI of the resource
	 * @return The resource content with the instance information as JSON, or an error message
	 */
	private static List<McpResourceContents> readInstance(ReadFilter readFilter, String tid, String uri) {
		try {

			String[] split = tid.split(":");
			String typeName = split[0];
			String id = split[1];

			// Convert string TID to TLID
			TLID tlid = IdentifierUtil.fromExternalForm(id);

			// Get the knowledge base
			KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();

			// Since we don't know the type, we need to search through all types
			KnowledgeObject ko = kb.getKnowledgeObject(typeName, tlid);

			if (ko == null) {
				return createErrorResult(uri, "Object with TID '" + tid + "' not found");
			}

			// Wrap it as a TLObject
			TLObject tlObject = WrapperFactory.getWrapper(ko);

			if (!readFilter.canDiscover(tlObject)) {
				// Deliberately the same answer as a TID that resolves to nothing. Saying "you may
				// not see this one" would confirm that an object with this TID exists, which is
				// itself a disclosure - the same rule ReadFilter follows in the value of a reference,
				// where the placeholder of such an object says nothing about it.
				return createErrorResult(uri, "Object with TID '" + tid + "' not found");
			}

			// Build JSON response with the attributes the calling account may read
			String json = buildInstanceJson(readFilter, tlObject, tid);

			McpResourceContents contents = McpResourceContents.text(uri, MIME_TYPE, json);

			return List.of(contents);

		} catch (Exception ex) {
			return createErrorResult(uri, "Error retrieving instance: " + ex.getMessage());
		}
	}

	/**
	 * Builds a JSON representation of the instance including the attributes the calling account may
	 * read. The account may discover the instance; it need not read it as a whole.
	 *
	 * @param readFilter The read filter of the calling account
	 * @param obj The TLObject to serialize
	 * @param tid The original TID as string
	 * @return JSON string with all instance information
	 */
	private static String buildInstanceJson(ReadFilter readFilter, TLObject obj, String tid) {
		StringWriter buffer = new StringWriter();
		try (JsonWriter json = JsonResponseBuilder.createWriter(buffer)) {
			json.beginObject();

			// Basic object information
			json.name("tid").value(tid);

			// Type information
			TLStructuredType type = obj.tType();
			if (type != null) {
				json.name("type");
				writeTypeInfo(json, type);
			}

			String representation = AgentRepresentations.represent(readFilter, obj, Level.FULL);
			if (representation != null) {
				// The description the application wrote for its agents, instead of the attributes.
				json.name(REPRESENTATION).value(representation);
			} else {
				// Attributes. ReadFilter is the one place a TLObject becomes something a client gets to
				// see: it leaves out an attribute the account may not read, and it filters the value
				// itself recursively, so a reference to an object the account may not discover is the
				// placeholder rather than an identity.
				json.name("attributes");
				writeJsonData(json, readFilter.attributesOf(obj));

				// Additional metadata
				json.name("metadata");
				json.beginObject();
				// The container is another object's identity, so it is disclosed only when that object is
				// discoverable - and the reference it is held by goes with it, because naming the attribute
				// while withholding the value says that there is a container the account may not see.
				TLObject container = (TLObject) readFilter.visible(obj.tContainer());
				json.name("container").value(container == null ? null : container.tId().toString());
				json.name("containerReference").value(container == null || obj.tContainerReference() == null
					? null : obj.tContainerReference().getName());
				json.name("transient").value(obj.tTransient());
				json.endObject(); // metadata
			}

			json.endObject(); // root

		} catch (IOException ex) {
			throw new RuntimeException("Failed to generate JSON: " + ex.getMessage(), ex);
		}

		return buffer.toString();
	}

	/**
	 * Writes type information to JSON output.
	 */
	private static void writeTypeInfo(JsonWriter json, TLStructuredType type) throws IOException {
		json.beginObject();
		json.name("name").value(type.getName());

		// Module information
		TLModule module = type.getModule();
		if (module != null) {
			json.name("module").value(module.getName());

			// Module label if available
			ResKey moduleKey = LabelVisitor.getModuleResourceKey(module);
			Resources resources = Resources.getInstance();
			String moduleLabel = resources.getString(moduleKey, null);
			if (moduleLabel != null && !moduleLabel.isEmpty()) {
				json.name("moduleLabel").value(moduleLabel);
			}
		}

		// Type label if available
		ResKey typeKey = TLModelNamingConvention.getTypeLabelKey(type);
		Resources resources = Resources.getInstance();
		String typeLabel = resources.getString(typeKey, null);
		if (typeLabel != null && !typeLabel.isEmpty()) {
			json.name("label").value(typeLabel);
		}

		// Model kind
		ModelKind kind = type.getModelKind();
		if (kind != null) {
			json.name("kind").value(kind.name().toLowerCase());
		}

		json.endObject();
	}

	/**
	 * Writes the JSON-compatible data {@link ReadFilter} produced.
	 *
	 * <p>
	 * The filter has already decided what may be disclosed and in what shape - primitives, lists,
	 * string-keyed maps, a discoverable object reduced to its identity, and the placeholder of an
	 * object the account may not discover - so this method makes no decision of its own and only
	 * serialises.
	 * </p>
	 */
	private static void writeJsonData(JsonWriter json, Object data) throws IOException {
		if (data == null) {
			json.nullValue();
		} else if (data instanceof Map<?, ?> map) {
			json.beginObject();
			for (Map.Entry<?, ?> entry : map.entrySet()) {
				json.name(String.valueOf(entry.getKey()));
				writeJsonData(json, entry.getValue());
			}
			json.endObject();
		} else if (data instanceof Iterable<?> items) {
			json.beginArray();
			for (Object item : items) {
				writeJsonData(json, item);
			}
			json.endArray();
		} else if (data instanceof Boolean value) {
			json.value(value.booleanValue());
		} else if (data instanceof Number value) {
			json.value(value);
		} else {
			json.value(String.valueOf(data));
		}
	}

	/**
	 * Creates an error result.
	 *
	 * @param uri The original URI
	 * @param message The error message
	 * @return The contents holding the error message
	 */
	private static List<McpResourceContents> createErrorResult(String uri, String message) {
		String errorJson = JsonResponseBuilder.buildErrorJson(message);

		McpResourceContents contents = McpResourceContents.text(uri, MIME_TYPE, errorJson);

		return List.of(contents);
	}
}