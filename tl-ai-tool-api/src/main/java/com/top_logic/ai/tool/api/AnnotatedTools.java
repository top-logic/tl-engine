/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.tool.api;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiFunction;

import de.haumacher.msgbuf.io.StringW;
import de.haumacher.msgbuf.json.JsonUtil;
import de.haumacher.msgbuf.json.JsonWriter;

import com.top_logic.ai.tool.api.json.JsonTree;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;

/**
 * Scans an object for {@link ToolMethod}-annotated methods and produces {@link Tool} instances.
 *
 * <p>Scans the full class hierarchy (declared methods of the class and all superclasses),
 * so annotated methods in base classes are discovered.</p>
 *
 * <p>Parameters of type {@link ToolExecutionContext} are automatically injected during execution
 * and excluded from the JSON Schema sent to the LLM.</p>
 *
 * <p>
 * A parameter of a model type ({@link TLObject} or a subtype) is declared to the model as the
 * {@code "TypeName:id"} string a tool result reports, and resolved back to the object before the
 * method is invoked - through {@link ToolExecutionContext#resolveObject(String)}, which runs the
 * read check of the run's principal. A Java tool therefore resolves an identifier exactly as a
 * configured script tool does, and cannot forget the check (Gitea #381). An identifier that names
 * nothing, or names something the principal may not read, fails as a
 * {@link ToolArgumentCoercionException}: the method never ran, so the turn is not rolled back.
 * </p>
 *
 * <p>
 * A parameter of type {@link BinaryData} takes a file in the same way: the model passes the
 * identifier of the object carrying the file, and the method receives the file with its name,
 * content type and content, resolved through {@link ToolExecutionContext#resolveFile(String)}. The
 * content never passes through the model.
 * </p>
 *
 * @see ToolMethod
 * @see P
 */
public final class AnnotatedTools {

	/**
	 * What a parameter of a model type is told to the model, appended to whatever the tool's author
	 * wrote about it.
	 */
	private static final String OBJECT_ID_HINT =
		"The object's identifier, in the form \"TypeName:id\" a tool result reports it in.";

	/**
	 * What a parameter holding a file is told to the model, appended to whatever the tool's author
	 * wrote about it.
	 */
	private static final String FILE_ID_HINT =
		"The identifier of the object carrying the file, in the form \"TypeName:id\" a tool result reports it"
			+ " in. Pass the identifier, never the content of the file.";

	/**
	 * Scan the given object for {@link ToolMethod}-annotated methods.
	 *
	 * <p>Walks the full class hierarchy so that inherited methods are included.</p>
	 *
	 * @param provider the object whose methods to scan
	 * @return a list of {@link Tool} instances, one per annotated method
	 */
	public static List<Tool> from(Object provider) {
		List<Tool> tools = new ArrayList<>();
		Set<String> seen = new HashSet<>();
		Class<?> clazz = provider.getClass();
		while (clazz != null && clazz != Object.class) {
			for (Method method : clazz.getDeclaredMethods()) {
				ToolMethod annotation = method.getAnnotation(ToolMethod.class);
				if (annotation == null) {
					continue;
				}
				String key = method.getName() + ":" + List.of(method.getParameterTypes());
				if (!seen.add(key)) {
					continue;
				}
				method.setAccessible(true);
				tools.add(createTool(provider, method, annotation));
			}
			clazz = clazz.getSuperclass();
		}
		return tools;
	}

	private static Tool createTool(Object provider, Method method, ToolMethod annotation) {
		String toolName = annotation.name().isEmpty() ? method.getName() : annotation.name();
		String description = String.join("\n", annotation.description());
		ToolMode mode = annotation.mode();
		boolean concurrencySafe = annotation.concurrencySafe();
		int truncationHint = annotation.truncationHint();
		ToolSchema schema = generateSchema(toolName, description, method);

		return new ReflectiveTool(toolName, description, schema, mode, concurrencySafe,
			truncationHint, annotation.group(), List.of(annotation.types()), annotation.marking(),
			provider, method, dryRunParameter(method, annotation.dryRun()),
			companion(method, annotation.check(), String.class, "check", "the refusal as a String"),
			unavailable(method, annotation.unavailable()),
			companion(method, annotation.commitMessage(), ResKey.class, "commit message", "a ResKey"),
			companion(method, annotation.preview(), ApprovalPreview.class, "preview", "an ApprovalPreview"),
			annotation.confirmEveryCall());
	}

	/**
	 * The parameter {@link ToolMethod#dryRun()} names, or <code>null</code> for a tool without a dry
	 * run.
	 *
	 * <p>
	 * Checked when the tool is created, not when it is called: a misspelled name would otherwise make
	 * every dry run a real call - one that changes data after its author promised it would not.
	 * </p>
	 */
	private static Parameter dryRunParameter(Method method, String name) {
		if (name.isEmpty()) {
			return null;
		}
		for (Parameter param : method.getParameters()) {
			if (param.getName().equals(name)) {
				if (param.getType() != boolean.class && param.getType() != Boolean.class) {
					throw new IllegalArgumentException("The dry-run parameter '" + name + "' of tool method '"
						+ method.getName() + "' is a " + param.getType().getSimpleName() + ", not a boolean.");
				}
				return param;
			}
		}
		throw new IllegalArgumentException("Tool method '" + method.getName() + "' names '" + name
			+ "' as its dry-run parameter, and has no parameter of that name.");
	}

	/**
	 * The method of the tool method's class that a companion property of {@link ToolMethod} - its
	 * {@link ToolMethod#check()}, {@link ToolMethod#commitMessage()} or {@link ToolMethod#preview()} -
	 * names, or <code>null</code> for an empty name.
	 *
	 * <p>
	 * Such a method takes exactly the parameters of the tool method and is invoked with the same
	 * arguments. Checked when the tool is created: a misspelled name fails there, not in a run.
	 * </p>
	 *
	 * @param method
	 *        The tool method.
	 * @param name
	 *        The name of the companion method.
	 * @param returnType
	 *        What the companion method must return.
	 * @param role
	 *        What the companion method is to the tool, for the error message.
	 * @param result
	 *        What the companion method must return, in words, for the error message.
	 */
	private static Method companion(Method method, String name, Class<?> returnType, String role, String result) {
		if (name.isEmpty()) {
			return null;
		}
		for (Class<?> clazz = method.getDeclaringClass(); clazz != null; clazz = clazz.getSuperclass()) {
			try {
				Method companion = clazz.getDeclaredMethod(name, method.getParameterTypes());
				if (companion.getReturnType() != returnType) {
					throw new IllegalArgumentException("The " + role + " '" + name + "' of tool method '"
						+ method.getName() + "' must return " + result + ".");
				}
				companion.setAccessible(true);
				return companion;
			} catch (NoSuchMethodException ex) {
				// Look further up.
			}
		}
		throw new IllegalArgumentException("Tool method '" + method.getName() + "' names '" + name
			+ "' as its " + role + ", and its class has no method of that name with the same parameters.");
	}

	/**
	 * The method {@link ToolMethod#unavailable()} names, or <code>null</code> for a tool that can act
	 * in every run.
	 *
	 * <p>
	 * Checked when the tool is created, like the {@link #companion(Method, String, Class, String, String) check}: a misspelled
	 * name would otherwise offer the tool in every run, which is the very failure the declaration is
	 * there to prevent.
	 * </p>
	 */
	private static Method unavailable(Method method, String name) {
		if (name.isEmpty()) {
			return null;
		}
		for (Class<?> clazz = method.getDeclaringClass(); clazz != null; clazz = clazz.getSuperclass()) {
			for (Method candidate : clazz.getDeclaredMethods()) {
				if (!candidate.getName().equals(name) || candidate.getParameterCount() != 1
					|| !isInjectedParam(candidate.getParameters()[0])) {
					continue;
				}
				if (candidate.getReturnType() != String.class) {
					throw new IllegalArgumentException("The method '" + name + "' that tool method '"
						+ method.getName() + "' asks whether it is available must return the reason as a String.");
				}
				candidate.setAccessible(true);
				return candidate;
			}
		}
		throw new IllegalArgumentException("Tool method '" + method.getName() + "' names '" + name
			+ "' as the method saying whether it is available, and its class has no method of that name"
			+ " taking the run's context.");
	}

	private static ToolSchema generateSchema(String toolName, String description, Method method) {
		String inputSchemaJson = buildInputSchemaJson(method);
		return new ToolSchema(toolName, description, inputSchemaJson);
	}

	private static String buildInputSchemaJson(Method method) {
		Parameter[] params = method.getParameters();
		try {
			StringW buffer = new StringW();
			try (JsonWriter json = new JsonWriter(buffer)) {
				json.beginObject();
				json.name("type").value("object");

				json.name("properties");
				json.beginObject();
				for (Parameter param : params) {
					if (isInjectedParam(param)) {
						continue;
					}
					P p = param.getAnnotation(P.class);
					String paramName = param.getName();
					json.name(paramName);
					writeParamSchema(json, param.getType(), param.getParameterizedType(), p);
				}
				json.endObject();

				List<String> required = new ArrayList<>();
				for (Parameter param : params) {
					if (isInjectedParam(param)) {
						continue;
					}
					P p = param.getAnnotation(P.class);
					if (p == null || p.required()) {
						required.add(param.getName());
					}
				}
				if (!required.isEmpty()) {
					json.name("required");
					json.beginArray();
					for (String name : required) {
						json.value(name);
					}
					json.endArray();
				}

				json.endObject();
			}
			return buffer.toString();
		} catch (IOException e) {
			throw new IllegalStateException("Failed to generate JSON Schema", e);
		}
	}

	private static boolean isInjectedParam(Parameter param) {
		return ToolExecutionContext.class.isAssignableFrom(param.getType());
	}

	private static void writeParamSchema(JsonWriter json, Class<?> type, Type genericType, P p) throws IOException {
		json.beginObject();
		writeTypeSchema(json, type, genericType);
		String description = paramDescription(type, genericType, p);
		if (!description.isEmpty()) {
			json.name("description").value(description);
		}
		json.endObject();
	}

	/**
	 * The description of one parameter: what its author wrote, plus - for a parameter that carries an
	 * object or a file - what the string is supposed to be. A model told only "the invoice" sends a
	 * label.
	 */
	private static String paramDescription(Class<?> type, Type genericType, P p) {
		String authored = p == null ? "" : p.value();
		String hint = identifierHint(type, genericType);
		if (hint == null) {
			return authored;
		}
		return authored.isEmpty() ? hint : authored + " " + hint;
	}

	/**
	 * What to tell the model about the identifier it passes for a model object, a file, or a list of
	 * them; <code>null</code> for a parameter taking no identifier.
	 */
	private static String identifierHint(Class<?> type, Type genericType) {
		Class<?> valueType = List.class.isAssignableFrom(type) ? resolveListElementType(genericType) : type;
		if (valueType == null) {
			return null;
		}
		if (TLObject.class.isAssignableFrom(valueType)) {
			return OBJECT_ID_HINT;
		}
		return isFile(valueType) ? FILE_ID_HINT : null;
	}

	/** Whether a parameter of the given type takes a file. */
	private static boolean isFile(Class<?> type) {
		return BinaryDataSource.class.isAssignableFrom(type) && type.isAssignableFrom(BinaryData.class);
	}

	/**
	 * Emits ONLY the {@code type} (and {@code items} / {@code properties} / {@code enum}) keys —
	 * no description, no opening/closing braces.
	 */
	private static void writeTypeSchema(JsonWriter json, Class<?> type, Type genericType) throws IOException {
		if (type == String.class) {
			json.name("type").value("string");
		} else if (type == int.class || type == Integer.class
				|| type == long.class || type == Long.class) {
			json.name("type").value("integer");
		} else if (type == double.class || type == Double.class
				|| type == float.class || type == Float.class) {
			json.name("type").value("number");
		} else if (type == boolean.class || type == Boolean.class) {
			json.name("type").value("boolean");
		} else if (type.isEnum()) {
			json.name("type").value("string");
			json.name("enum");
			json.beginArray();
			for (Object constant : type.getEnumConstants()) {
				json.value(((Enum<?>) constant).name());
			}
			json.endArray();
		} else if (List.class.isAssignableFrom(type)) {
			json.name("type").value("array");
			json.name("items");
			json.beginObject();
			Class<?> elementType = resolveListElementType(genericType);
			Type elementGenericType = resolveListElementGenericType(genericType);
			if (elementType != null) {
				writeTypeSchema(json, elementType, elementGenericType);
			} else {
				json.name("type").value("string");
			}
			json.endObject();
		} else if (TLObject.class.isAssignableFrom(type) || isFile(type)) {
			// An object travels as its identifier, and a file as the identifier of the object carrying
			// it: the model reads one in a tool result and names it again here. The framework resolves
			// it back before the tool method is invoked.
			json.name("type").value("string");
		} else if (type.isRecord()) {
			writeRecordSchema(json, type);
		} else {
			// Fallback for non-record POJOs: an open object schema. The LLM may struggle
			// without per-field info, but at least it knows to emit an object, not a string.
			json.name("type").value("object");
			json.name("additionalProperties").value(true);
		}
	}

	private static void writeRecordSchema(JsonWriter json, Class<?> type) throws IOException {
		json.name("type").value("object");
		json.name("properties");
		json.beginObject();
		for (RecordComponent rc : type.getRecordComponents()) {
			json.name(rc.getName());
			json.beginObject();
			writeTypeSchema(json, rc.getType(), rc.getGenericType());
			json.endObject();
		}
		json.endObject();
		// additionalProperties:false keeps the schema strict; LLMs respect it.
		json.name("additionalProperties").value(false);
	}

	private static Class<?> resolveListElementType(Type listGenericType) {
		if (listGenericType instanceof ParameterizedType pt) {
			Type arg = pt.getActualTypeArguments()[0];
			if (arg instanceof Class<?> c) {
				return c;
			}
			if (arg instanceof ParameterizedType apt && apt.getRawType() instanceof Class<?> rc) {
				return rc;
			}
		}
		return null;
	}

	private static Type resolveListElementGenericType(Type listGenericType) {
		if (listGenericType instanceof ParameterizedType pt) {
			return pt.getActualTypeArguments()[0];
		}
		return null;
	}

	// --- Argument coercion ---

	/**
	 * Coerce a JSON-parsed value to the target Java parameter type.
	 *
	 * @param context
	 *        The call being served, which resolves an identifier of a model-typed parameter into the
	 *        object - under the read rights of the run's principal. May be {@code null} only where no
	 *        parameter carries an object.
	 * @throws ToolArgumentCoercionException with a clean, LLM-facing message on type mismatch.
	 *         Always thrown before the tool method is invoked — safe to treat as synthetic
	 *         (no side effects) by callers deciding whether to roll back a transaction.
	 */
	static Object coerceArg(Object value, Class<?> targetType, Type genericType, String paramName,
			ToolExecutionContext context) {
		if (value == null) {
			if (targetType.isPrimitive()) {
				throw new ToolArgumentCoercionException(
					I18NConstants.ERROR_ARGUMENT_REQUIRED__PARAMETER_TYPE.fill(paramName, targetType.getSimpleName()));
			}
			return null;
		}

		try {
			return doCoerce(value, targetType, genericType, context);
		} catch (ToolArgumentCoercionException e) {
			// Already phrased for the model - a resolution that failed says why, and restating it as
			// a type mismatch would replace the reason with a guess.
			throw e;
		} catch (NotJson e) {
			// The model wrote the value as a text, and the text is no JSON either: the type of the
			// value says nothing the model can act on, the place of the parse error does.
			throw new ToolArgumentCoercionException(
				I18NConstants.ERROR_ARGUMENT_NOT_JSON__PARAMETER_TYPE_REASON.fill(paramName,
					targetType.getSimpleName(), ExceptionUtil.reasonKey(e)),
				e);
		} catch (IllegalArgumentException e) {
			throw new ToolArgumentCoercionException(
				I18NConstants.ERROR_ARGUMENT_TYPE_MISMATCH__PARAMETER_TYPE_VALUE_REASON.fill(paramName,
					targetType.getSimpleName(), String.valueOf(value), ExceptionUtil.reasonKey(e)),
				e);
		}
	}

	private static Object doCoerce(Object value, Class<?> targetType, Type genericType,
			ToolExecutionContext context) {
		if (targetType == String.class) {
			return value instanceof Map<?, ?> || value instanceof List<?> ? jsonText(value) : value.toString();
		}

		if (targetType == int.class || targetType == Integer.class) {
			if (value instanceof Number n) {
				return n.intValue();
			}
			return Integer.parseInt(value.toString());
		}

		if (targetType == long.class || targetType == Long.class) {
			if (value instanceof Number n) {
				return n.longValue();
			}
			return Long.parseLong(value.toString());
		}

		if (targetType == double.class || targetType == Double.class) {
			if (value instanceof Number n) {
				return n.doubleValue();
			}
			return Double.parseDouble(value.toString());
		}

		if (targetType == float.class || targetType == Float.class) {
			if (value instanceof Number n) {
				return n.floatValue();
			}
			return Float.parseFloat(value.toString());
		}

		if (targetType == boolean.class || targetType == Boolean.class) {
			if (value instanceof Boolean b) {
				return b;
			}
			return Boolean.parseBoolean(value.toString());
		}

		if (targetType.isEnum()) {
			@SuppressWarnings({"unchecked", "rawtypes"})
			Object enumValue = Enum.valueOf((Class<Enum>) targetType, value.toString());
			return enumValue;
		}

		if (TLObject.class.isAssignableFrom(targetType)) {
			return resolveObject(value, targetType, context);
		}

		if (isFile(targetType)) {
			return resolveFile(value, targetType, context);
		}

		if (List.class.isAssignableFrom(targetType) && value instanceof List<?> list) {
			return coerceList(list, genericType, context);
		}

		if (targetType.isRecord() && value instanceof Map<?, ?> map) {
			return coerceRecord(map, targetType, context);
		}

		// LLMs sometimes stringify complex args as JSON text instead of emitting a real object.
		if (value instanceof String s) {
			String trimmed = s.trim();
			if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
				Object parsed = parseJsonTree(s);
				return doCoerce(parsed, targetType, genericType, context);
			}
		}

		return value;
	}

	/**
	 * Turns the identifier the model wrote into the object the parameter declares.
	 *
	 * <p>
	 * The read check lives in {@link ToolExecutionContext#resolveObject(String)}, so this only
	 * reports the two ways it can say no as the exception that tells the caller the tool never ran: an
	 * object of the wrong type is as unusable to the method as one that does not exist.
	 * </p>
	 */
	private static Object resolveObject(Object value, Class<?> targetType, ToolExecutionContext context) {
		if (targetType.isInstance(value)) {
			// Already the object: a caller that holds one - TL-Script's aiCallTool, a test - passes it
			// rather than writing its identifier out for this method to read back. Nothing to check
			// either: whoever produced the object read it with their own rights.
			return value;
		}
		String id = String.valueOf(value);
		Object resolved = resolve(id, targetType, context, ToolExecutionContext::resolveObject);
		if (!targetType.isInstance(resolved)) {
			throw new ToolArgumentCoercionException(
				I18NConstants.ERROR_ARGUMENT_WRONG_OBJECT_TYPE__ID_TYPE.fill(id, targetType.getSimpleName()));
		}
		return resolved;
	}

	/**
	 * Turns the identifier the model wrote into the file of the object it names.
	 *
	 * <p>
	 * The read check lives in {@link ToolExecutionContext#resolveFile(String)}. A caller that holds the
	 * file passes it through, and one that holds the object carrying it has the object read with the
	 * rights of the run, as if it had written its identifier.
	 * </p>
	 */
	private static BinaryData resolveFile(Object value, Class<?> targetType, ToolExecutionContext context) {
		if (value instanceof BinaryDataSource file) {
			return file.toData();
		}
		String id = value instanceof TLObject object && object.tId() != null ? object.tId().asString()
			: String.valueOf(value);
		return resolve(id, targetType, context, ToolExecutionContext::resolveFile);
	}

	/**
	 * Resolves an identifier with the given method of the context, and translates its refusal into the
	 * exception that tells the caller the tool never ran.
	 */
	private static <T> T resolve(String id, Class<?> targetType, ToolExecutionContext context,
			BiFunction<ToolExecutionContext, String, T> resolution) {
		if (context == null) {
			throw new IllegalStateException("A tool parameter of type " + targetType.getSimpleName()
				+ " is resolved under the read rights of the run's principal, and this call names no"
				+ " context to ask. Execute the tool with the context of an agent run.");
		}
		try {
			return resolution.apply(context, id);
		} catch (IllegalArgumentException e) {
			throw new ToolArgumentCoercionException(ExceptionUtil.reasonKey(e), e);
		}
	}

	private static List<Object> coerceList(List<?> list, Type genericType, ToolExecutionContext context) {
		Class<?> elementType = resolveListElementType(genericType);
		Type elementGenericType = resolveListElementGenericType(genericType);
		if (elementType == null || elementType == String.class) {
			return new ArrayList<>(list);
		}
		List<Object> result = new ArrayList<>(list.size());
		for (Object item : list) {
			result.add(doCoerce(item, elementType, elementGenericType, context));
		}
		return result;
	}

	private static Object coerceRecord(Map<?, ?> map, Class<?> recordType, ToolExecutionContext context) {
		RecordComponent[] components = recordType.getRecordComponents();
		Object[] args = new Object[components.length];
		for (int i = 0; i < components.length; i++) {
			RecordComponent rc = components[i];
			Object raw = map.get(rc.getName());
			if (raw == null && !map.containsKey(rc.getName())) {
				// Field omitted by the LLM — use a sensible default instead of failing.
				args[i] = primitiveDefault(rc.getType());
			} else {
				args[i] = coerceArg(raw, rc.getType(), rc.getGenericType(), rc.getName(), context);
			}
		}
		try {
			Class<?>[] paramTypes = new Class<?>[components.length];
			for (int i = 0; i < components.length; i++) {
				paramTypes[i] = components[i].getType();
			}
			return recordType.getDeclaredConstructor(paramTypes).newInstance(args);
		} catch (ReflectiveOperationException e) {
			throw new ToolArgumentCoercionException(
				I18NConstants.ERROR_ARGUMENT_RECORD__TYPE_VALUES_REASON.fill(recordType.getSimpleName(),
					String.valueOf(map), ExceptionUtil.reasonKey(e)),
				e);
		}
	}

	private static Object primitiveDefault(Class<?> type) {
		if (type == boolean.class) return Boolean.FALSE;
		if (type == int.class) return Integer.valueOf(0);
		if (type == long.class) return Long.valueOf(0L);
		if (type == double.class) return Double.valueOf(0.0);
		if (type == float.class) return Float.valueOf(0.0f);
		return null;
	}

	// --- msgbuf-based JSON string → Map/List tree ---

	/**
	 * The array or object a model wrote for a parameter that takes a text, as the JSON the model wrote.
	 *
	 * <p>
	 * A parameter whose text is JSON gets the structure itself from some models. A structure holding
	 * anything but JSON data comes from a caller in the application and is taken as it prints itself.
	 * </p>
	 */
	private static String jsonText(Object structure) {
		StringW buffer = new StringW();
		try (JsonWriter json = new JsonWriter(buffer)) {
			JsonUtil.writeJsonValue(json, structure);
		} catch (IOException | IllegalArgumentException ex) {
			return structure.toString();
		}
		return buffer.toString();
	}

	private static Object parseJsonTree(String json) {
		try {
			return JsonTree.parseValue(json);
		} catch (IOException e) {
			String repaired = closeTypographicQuotes(json);
			if (!repaired.equals(json)) {
				try {
					return JsonTree.parseValue(repaired);
				} catch (IOException ignored) {
					// The fault is another one; the first message names it.
				}
			}
			throw new NotJson(e.getMessage(), e);
		}
	}

	/**
	 * The given JSON text with every plain quotation mark that closes a typographic quote inside a
	 * string replaced by the typographic closing mark.
	 *
	 * <p>
	 * A model writing German puts quotes as {@code „Wort"}: the opening mark typographic, the
	 * closing one the plain {@code "} - which ends the JSON string in the middle of the text. A
	 * provider that cannot parse the arguments hands the whole value over as a string, and the call
	 * failed with nothing the model could correct (22 calls of one evaluation run, every one of them
	 * this fault). A plain mark after an open {@code „} or {@code “} inside a string is read as the
	 * mark that closes it: {@code “} after {@code „}, {@code ”} after {@code “}. Used only when the
	 * text does not parse as it is.
	 * </p>
	 */
	static String closeTypographicQuotes(String json) {
		StringBuilder result = new StringBuilder(json.length());
		boolean inString = false;
		boolean escaped = false;
		char open = 0;
		for (int i = 0; i < json.length(); i++) {
			char c = json.charAt(i);
			if (!inString) {
				inString = c == '"';
				result.append(c);
				continue;
			}
			if (escaped) {
				escaped = false;
			} else if (c == '\\') {
				escaped = true;
			} else if (c == '\u201E') {
				open = c;
			} else if (c == '\u201C') {
				open = open == '\u201E' ? 0 : c;
			} else if (c == '\u201D') {
				open = 0;
			} else if (c == '"') {
				if (open != 0) {
					result.append(open == '\u201E' ? '\u201C' : '\u201D');
					open = 0;
					continue;
				}
				inString = false;
			}
			result.append(c);
		}
		return result.toString();
	}

	/** A text that is no JSON, where a parameter wants a JSON value. */
	private static final class NotJson extends IllegalArgumentException {

		NotJson(String message, Throwable cause) {
			super(message, cause);
		}
	}

	// --- ReflectiveTool ---

	/**
	 * A {@link Tool} backed by a reflective method invocation.
	 */
	private static final class ReflectiveTool implements Tool {

		private final String _name;

		private final String _description;

		private final ToolSchema _schema;

		private final ToolMode _mode;

		private final boolean _concurrencySafe;

		private final int _truncationHint;

		private final String _group;

		private final List<String> _types;

		private final AnswerMarking _marking;

		private final Object _provider;

		private final Method _method;

		private final Parameter _dryRun;

		private final Method _check;

		private final Method _unavailable;

		private final Method _commitMessage;

		private final Method _preview;

		private final boolean _confirmEveryCall;

		ReflectiveTool(String name, String description, ToolSchema schema,
				ToolMode mode, boolean concurrencySafe, int truncationHint, String group,
				List<String> types, AnswerMarking marking, Object provider, Method method, Parameter dryRun,
				Method check, Method unavailable, Method commitMessage, Method preview,
				boolean confirmEveryCall) {
			_name = name;
			_description = description;
			_schema = schema;
			_mode = mode;
			_concurrencySafe = concurrencySafe;
			_truncationHint = truncationHint;
			_group = group;
			_types = types;
			_marking = marking;
			_provider = provider;
			_method = method;
			_dryRun = dryRun;
			_check = check;
			_unavailable = unavailable;
			_commitMessage = commitMessage;
			_preview = preview;
			_confirmEveryCall = confirmEveryCall;
		}

		@Override
		public String name() {
			return _name;
		}

		@Override
		public String description() {
			return _description;
		}

		@Override
		public ToolSchema schema() {
			return _schema;
		}

		@Override
		public ToolMode mode() {
			return _mode;
		}

		/**
		 * {@link ToolMode#READ} for a call whose dry-run parameter is {@code true}.
		 *
		 * <p>
		 * The parameter is read with the coercion {@link #execute(Map, ToolExecutionContext)} applies
		 * to it, so the two cannot disagree about whether a call is a dry run: this answer decides that
		 * nobody is asked, and the method's own argument decides what it does. A value that does not
		 * coerce is no dry run - the call then fails on that value before it runs.
		 * </p>
		 */
		@Override
		public ToolMode mode(Map<String, Object> arguments) {
			if (_dryRun == null || arguments == null) {
				return _mode;
			}
			try {
				Object dryRun = coerceArg(arguments.get(_dryRun.getName()), _dryRun.getType(),
					_dryRun.getParameterizedType(), _dryRun.getName(), null);
				return Boolean.TRUE.equals(dryRun) ? ToolMode.READ : _mode;
			} catch (ToolArgumentCoercionException ex) {
				return _mode;
			}
		}

		@Override
		public String refusal(Map<String, Object> arguments, ToolExecutionContext context) {
			if (_check == null) {
				return null;
			}
			Object[] invokeArgs;
			try {
				invokeArgs = invokeArgs(arguments, context);
			} catch (ToolArgumentCoercionException ex) {
				// The call would fail on this argument before it ran; saying so now is the same answer.
				return ex.getMessage();
			}
			return (String) invokeCompanion(_check, invokeArgs, "check");
		}

		/**
		 * The answer of the {@link ToolMethod#commitMessage() commit message method}, invoked with
		 * the arguments the tool method would be invoked with; <code>null</code> for arguments that
		 * do not coerce - the call then fails on them when it runs.
		 */
		@Override
		public ResKey commitMessage(Map<String, Object> arguments, ToolExecutionContext context) {
			if (_commitMessage == null) {
				return Tool.super.commitMessage(arguments, context);
			}
			Object[] invokeArgs;
			try {
				invokeArgs = invokeArgs(arguments, context);
			} catch (ToolArgumentCoercionException ex) {
				return null;
			}
			return (ResKey) invokeCompanion(_commitMessage, invokeArgs, "commit message");
		}

		/**
		 * The answer of the {@link ToolMethod#preview() preview method}, invoked with the arguments the
		 * tool method would be invoked with. Arguments that do not coerce are reported.
		 */
		@Override
		public ApprovalPreview approvalPreview(Map<String, Object> arguments, ToolExecutionContext context) {
			if (_preview == null) {
				return null;
			}
			return (ApprovalPreview) invokeCompanion(_preview, invokeArgs(arguments, context), "preview");
		}

		private Object invokeCompanion(Method companion, Object[] invokeArgs, String role) {
			try {
				return companion.invoke(_provider, invokeArgs);
			} catch (InvocationTargetException e) {
				Throwable cause = e.getCause();
				if (cause instanceof RuntimeException re) {
					throw re;
				}
				throw new RuntimeException(cause.getMessage(), cause);
			} catch (IllegalAccessException e) {
				throw new RuntimeException("Cannot invoke the " + role + " of tool method: " + _method.getName(), e);
			}
		}

		@Override
		public String unavailableReason(ToolExecutionContext context) {
			if (_unavailable == null) {
				return null;
			}
			try {
				return (String) _unavailable.invoke(_provider, context);
			} catch (InvocationTargetException e) {
				Throwable cause = e.getCause();
				if (cause instanceof RuntimeException re) {
					throw re;
				}
				throw new RuntimeException(cause.getMessage(), cause);
			} catch (IllegalAccessException e) {
				throw new RuntimeException("Cannot ask tool method '" + _method.getName() + "' whether it is available.",
					e);
			}
		}

		@Override
		public boolean confirmEveryCall() {
			return _confirmEveryCall;
		}

		@Override
		public boolean isConcurrencySafe() {
			return _concurrencySafe;
		}

		@Override
		public String group() {
			return _group;
		}

		@Override
		public List<String> types() {
			return _types;
		}

		/**
		 * The method's arguments for the given call: each one coerced to its parameter's type, the
		 * context where the method takes it.
		 */
		private Object[] invokeArgs(Map<String, Object> args, ToolExecutionContext context) {
			Parameter[] params = _method.getParameters();
			Object[] invokeArgs = new Object[params.length];

			for (int i = 0; i < params.length; i++) {
				if (isInjectedParam(params[i])) {
					invokeArgs[i] = context;
				} else {
					String paramName = params[i].getName();
					Object rawValue = args.get(paramName);
					invokeArgs[i] = coerceArg(rawValue, params[i].getType(),
						params[i].getParameterizedType(), paramName, context);
				}
			}
			return invokeArgs;
		}

		@Override
		public ToolResult execute(Map<String, Object> args, ToolExecutionContext context) {
			Object[] invokeArgs = invokeArgs(args, forOwnText(context));

			try {
				Object result = _method.invoke(_provider, invokeArgs);
				if (_method.getReturnType() == void.class) {
					// The framework's own word for "it worked", not an answer of the tool's.
					return new ToolResult("Success", null, _truncationHint);
				}
				if (result == null) {
					return new ToolResult("null", null, _truncationHint);
				}
				if (result instanceof ToolResult toolResult) {
					// A tool that returns the structured result speaks for itself: keep its summary,
					// its content and whether it reports a failure, and only fill in the truncation
					// hint it did not specify.
					ToolResult hinted = toolResult.truncationHint() < 0
						? new ToolResult(toolResult.text(), toolResult.summary(), _truncationHint,
							toolResult.content(), toolResult.failed())
						: toolResult;
					return marked(hinted);
				}
				return marked(new ToolResult(result.toString(), null, _truncationHint));
			} catch (InvocationTargetException e) {
				Throwable cause = e.getCause();
				if (cause instanceof RuntimeException re) {
					throw re;
				}
				throw new RuntimeException(cause.getMessage(), cause);
			} catch (IllegalAccessException e) {
				throw new RuntimeException("Cannot invoke tool method: " + _method.getName(), e);
			}
		}

		/**
		 * The given context with the {@link ToolExecutionContext#maxResultChars() character budget}
		 * that is left for the method's own text, once {@link #marked(ToolResult)} has wrapped it.
		 */
		private ToolExecutionContext forOwnText(ToolExecutionContext context) {
			if (context == null || _marking != AnswerMarking.FRAMEWORK) {
				return context;
			}
			int budget = context.maxResultChars();
			if (budget == ToolExecutionContext.UNLIMITED_RESULT_CHARS) {
				return context;
			}
			int envelope = UntrustedEnvelope.MODEL_DATA.wrap(_name, "").length();
			return context.withMaxResultChars(Math.max(0, budget - envelope));
		}

		/**
		 * The answer as the model is to read it: marked as untrusted content unless this tool says
		 * somebody else does that, or does not need to.
		 *
		 * <p>
		 * <b>The whole answer, not the successful half of it.</b> A reflective tool hands back a
		 * string; nothing here can tell a disclosed record from the tool's own sentence about a call
		 * that failed, and a rule that held only for some answers would be a rule the model cannot
		 * use. A tool that must draw that line draws it itself, with {@link AnswerMarking#TOOL}.
		 * </p>
		 *
		 * <p>
		 * The content parts are marked too, and not only {@link ToolResult#text()}: a multimodal
		 * result is read by the model <em>through</em> its parts, so marking the text alone would mark
		 * the one rendering nobody sees. Images and documents pass through untouched - they are not
		 * text and cannot carry a tag.
		 * </p>
		 */
		private ToolResult marked(ToolResult result) {
			if (_marking != AnswerMarking.FRAMEWORK) {
				return result;
			}
			String text = mark(result.text());
			List<ToolContent> content = result.content();
			if (text.equals(result.text()) && content.isEmpty()) {
				return result;
			}
			List<ToolContent> markedContent = new ArrayList<>(content.size());
			for (ToolContent part : content) {
				markedContent.add(part instanceof ToolContent.Text textPart
					? new ToolContent.Text(mark(textPart.text()))
					: part);
			}
			return new ToolResult(text, result.summary(), result.truncationHint(), markedContent,
				result.failed());
		}

		/**
		 * The given text marked, unless there is nothing to mark (an empty answer) or it is marked
		 * already.
		 */
		private String mark(String text) {
			return text.isBlank() || UntrustedEnvelope.isMarked(text) ? text
				: UntrustedEnvelope.MODEL_DATA.wrap(_name, text);
		}
	}

	private AnnotatedTools() {
		// static utility
	}
}
