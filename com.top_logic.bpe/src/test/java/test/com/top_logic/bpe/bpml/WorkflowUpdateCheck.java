/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.bpe.bpml;

import static junit.framework.Assert.*;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.xml.stream.XMLStreamException;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.bpe.bpml.BPMLDefinitions;
import com.top_logic.bpe.bpml.exporter.BPMLExporter;
import com.top_logic.bpe.bpml.model.Collaboration;
import com.top_logic.bpe.bpml.model.Externalized;
import com.top_logic.bpe.execution.model.TlBpeExecutionFactory;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLModule;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.wrap.Group;
import com.top_logic.util.model.ModelService;

/**
 * Checks for workflow definitions that nothing is lost, when a workflow is updated from its own
 * unchanged diagram or file, or when it is exported and imported again.
 */
public class WorkflowUpdateCheck {

	/** The namespace that identifies a file as BPMN. */
	private static final String BPMN_NAMESPACE = "http://www.omg.org/spec/BPMN/20100524/MODEL";

	/** An automatically created key of a text. */
	private static final Pattern DYNAMIC_KEY = Pattern.compile("dynamic\\.[-0-9a-f]+");

	/** A group in the actors of a lane. */
	private static final Pattern GROUP = Pattern.compile("<group name=\"([^\"]+)\"");

	/** The model type of a participant. */
	private static final Pattern MODEL_TYPE = Pattern.compile("modelType value=\"([^\":]+):([^\"]+)\"");

	/**
	 * Checks each workflow definition below the given directories.
	 *
	 * @return The number of workflow definitions.
	 */
	public static int checkAll(String... directories) throws IOException {
		List<String> problems = new ArrayList<>();
		List<Path> files = new ArrayList<>();
		for (String directory : directories) {
			try (Stream<Path> paths = Files.walk(new File(directory).toPath())) {
				paths.filter(WorkflowUpdateCheck::isWorkflow).sorted().forEach(files::add);
			}
		}
		for (Path file : files) {
			try {
				check(BinaryDataFactory.createBinaryData(file.toFile()));
			} catch (Throwable ex) {
				problems.add(file.getFileName() + ": " + ex + (ex.getCause() != null ? " Cause: " + ex.getCause() : ""));
			}
		}
		assertTrue(problems.size() + " of " + files.size() + ":\n" + String.join("\n", problems), problems.isEmpty());
		return files.size();
	}

	private static boolean isWorkflow(Path file) {
		try {
			return file.getFileName().toString().matches(".*\\.(xml|bpmn|bpml)")
				&& Files.readString(file, StandardCharsets.UTF_8).contains(BPMN_NAMESPACE);
		} catch (IOException ex) {
			throw new AssertionError("Cannot read: " + file, ex);
		}
	}

	/** Checks the given workflow definition. */
	public static void check(BinaryData file) throws Exception {
		check(importWorkflow(file));
	}

	/** Imports the given workflow definition and creates the groups and types that it uses. */
	public static Collaboration importWorkflow(BinaryData file) throws IOException {
		String content;
		try (InputStream in = file.getStream()) {
			content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		inTransaction(() -> {
			createContext(content);
			return null;
		});
		return inTransaction(() -> BPMLDefinitions.importCollaboration(file));
	}

	/** Checks the given workflow. */
	public static void check(Collaboration workflow) {
		checkUnchanged("diagram", workflow, w -> BPMLDefinitions.updateFromDiagram(w, diagram(w)));
		checkUnchanged("file", workflow,
			w -> BPMLDefinitions.updateCollaboration(w, BPMLDefinitions.export(w, false), false));
		checkUnchanged("file with extensions", workflow,
			w -> BPMLDefinitions.updateCollaboration(w, BPMLDefinitions.export(w, false), true));

		checkUnchanged("indented file with extensions", workflow,
			w -> BPMLDefinitions.updateCollaboration(w, BPMLDefinitions.export(w, true), true));

		for (boolean indented : new boolean[] { false, true }) {
			Collaboration copy = inTransaction(
				() -> BPMLDefinitions.importCollaboration(BPMLDefinitions.export(workflow, indented)));
			assertEquals("Export and import", describe(byId(workflow)), describe(byId(copy)));
			assertEquals("Export", xml(workflow), xml(copy));
		}
	}

	/** Creates the groups and types that the given workflow uses, if they do not exist. */
	private static void createContext(String workflow) {
		GROUP.matcher(workflow).results().map(match -> match.group(1)).distinct()
			.filter(name -> Group.getGroupByName(name) == null).forEach(Group::createGroup);
		MODEL_TYPE.matcher(workflow).results().forEach(match -> {
			TLModule module = ModelService.getApplicationModel().getModule(match.group(1));
			if (module.getType(match.group(2)) == null) {
				TLClass type = TLModelUtil.addClass(module, match.group(2));
				type.getGeneralizations().add(TlBpeExecutionFactory.getProcessExecutionType());
			}
		});
	}

	private static void checkUnchanged(String source, Collaboration workflow, Consumer<Collaboration> update) {
		Map<TLObject, Map<String, Object>> before = snapshot(workflow);
		String xml = xml(workflow);
		try {
			inTransaction(() -> {
				update.accept(workflow);
				return null;
			});
		} catch (RuntimeException | AssertionError ex) {
			throw new AssertionError("Update from " + source + ": " + ex, ex);
		}
		Map<TLObject, Map<String, Object>> after = snapshot(workflow);
		assertEquals("Elements after update from " + source, before.keySet(), after.keySet());
		for (Entry<TLObject, Map<String, Object>> entry : before.entrySet()) {
			assertEquals("Values of " + entry.getKey() + " after update from " + source, entry.getValue(),
				after.get(entry.getKey()));
		}
		assertEquals("Export after update from " + source, xml, xml(workflow));
	}

	/** The XML handed to a diagram editor. */
	public static String diagram(Collaboration workflow) {
		try {
			StringWriter buffer = new StringWriter();
			new BPMLExporter(buffer, false).exportBPML(workflow);
			return buffer.toString();
		} catch (XMLStreamException ex) {
			throw new AssertionError(ex);
		}
	}

	/** The exported file of the given workflow. */
	public static String xml(Collaboration workflow) {
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			BPMLDefinitions.exportXml(workflow, out, false);
			return unifyLineBreaks(out.toString(StandardCharsets.UTF_8));
		} catch (IOException ex) {
			throw new AssertionError(ex);
		}
	}

	/** The stored values of the given workflow and all its parts. */
	private static Map<TLObject, Map<String, Object>> snapshot(Collaboration workflow) {
		Map<TLObject, Map<String, Object>> result = new LinkedHashMap<>();
		addPart(result, workflow);
		return result;
	}

	private static void addPart(Map<TLObject, Map<String, Object>> result, TLObject part) {
		if (result.containsKey(part)) {
			return;
		}
		Map<String, Object> values = new TreeMap<>();
		result.put(part, values);
		for (TLStructuredTypePart attribute : part.tType().getAllParts()) {
			if (attribute.isDerived()) {
				continue;
			}
			Object value = StorageWithFallback.getStoredValue(part, attribute);
			values.put(attribute.getName(), comparable(value));
			if (attribute.getModelKind() == ModelKind.REFERENCE && ((TLReference) attribute).getEnd().isComposite()) {
				if (value instanceof Collection<?> children) {
					children.forEach(child -> addPart(result, (TLObject) child));
				} else if (value != null) {
					addPart(result, (TLObject) value);
				}
			}
		}
	}

	private static Object comparable(Object value) {
		if (value instanceof Collection<?> || value instanceof TLObject) {
			return value;
		}
		if (value instanceof ConfigurationItem config) {
			// Each import creates its own key for a label.
			return DYNAMIC_KEY.matcher(TypedConfiguration.toStringRaw(TypedConfiguration.copy(config)))
				.replaceAll("dynamic");
		}
		return value == null ? null : StringServices.nonEmpty(unifyLineBreaks(value.toString()));
	}

	/** An XML parser reads each line break as line feed. */
	private static String unifyLineBreaks(String text) {
		return text.replace("\r\n", "\n");
	}

	private static Map<String, Map<String, Object>> byId(Collaboration workflow) {
		Map<String, Map<String, Object>> result = new TreeMap<>();
		snapshot(workflow).forEach((part, values) -> result.put(id(part), values));
		return result;
	}

	/** The given values with references to other elements replaced by the type and ID of the element. */
	private static String describe(Map<String, Map<String, Object>> parts) {
		StringBuilder result = new StringBuilder();
		parts.forEach((id, values) -> {
			result.append(id).append('\n');
			values.forEach((name, value) -> result.append("  " + name + " = " + ids(value) + "\n"));
		});
		return result.toString();
	}

	private static String ids(Object value) {
		if (value instanceof Set<?> elements) {
			return elements.stream().map(WorkflowUpdateCheck::id).sorted().toList().toString();
		}
		if (value instanceof List<?> elements) {
			return elements.stream().map(WorkflowUpdateCheck::id).toList().toString();
		}
		return id(value);
	}

	private static String id(Object value) {
		if (value instanceof Externalized element && element.getExtId() != null) {
			return element.tType().getName() + " " + element.getExtId();
		}
		if (value instanceof Collaboration) {
			return "Collaboration without ID";
		}
		TLObject container = value instanceof TLObject object ? object.tContainer() : null;
		return container instanceof Externalized
			? ((TLObject) value).tType().getName() + " of " + id(container)
			: Objects.toString(value);
	}

	/** Executes the given change in a transaction. */
	public static <T> T inTransaction(Change<T> change) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			T result = change.execute();
			tx.commit();
			return result;
		}
	}

	/** A change of the knowledge base. */
	public interface Change<T> {
		/** Performs the change. */
		T execute();
	}

}
