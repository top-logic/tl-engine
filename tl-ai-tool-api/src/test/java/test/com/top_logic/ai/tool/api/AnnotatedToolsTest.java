/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.tool.api;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.CancellationToken;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ProgressReporter;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolArgumentCoercionException;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Tests for {@link AnnotatedTools} schema generation and argument coercion with complex types.
 */
public class AnnotatedToolsTest extends TestCase {

    public record Item(String name, int qty) {}
    public record Order(String customer, List<Item> items) {}

    public static class TestTools {
        // Marking is off here so that these tests assert the coerced arguments and nothing else;
        // what the framework puts around an answer is TestAnnotatedToolMarking's subject.
        @ToolMethod(description = "Submit an order", marking = AnswerMarking.NONE)
        public String submit(@P("the order") Order order) {
            return "ok:" + order.customer() + ":" + order.items().size();
        }
    }

    /** A tool whose text parameter takes JSON. */
    public static class TextTools {
        @ToolMethod(description = "Repeats the text", marking = AnswerMarking.NONE)
        public String repeat(@P("the options, as JSON") String options) {
            return options;
        }
    }

    /** A parameter taking a text gets the structure a model wrote for it as JSON, not as Java prints it. */
    public void testATextParameterTakesAStructureAsJson() {
        assertEquals("[\"A, B\",{\"label\":\"C \\\"D\\\"\"},1,true]",
            repeated(List.of("A, B", Map.of("label", "C \"D\""), 1, true)));
        assertEquals("{\"a\":[1]}", repeated(Map.of("a", List.of(1))));
        assertEquals("[A]", repeated("[A]"));
        assertEquals("5", repeated(5));
    }

    private static String repeated(Object options) {
        return AnnotatedTools.from(new TextTools()).get(0).execute(Map.of("options", options), null).text();
    }

    /** */
    public void testRecordSchemaIsNestedObject() {
        List<Tool> tools = AnnotatedTools.from(new TestTools());
        assertEquals(1, tools.size());
        String schema = tools.get(0).schema().inputSchemaJson();
        // Order is a record → should be an object with properties, not a String fallback.
        assertTrue("Schema should contain 'type:object' for order: " + schema,
            schema.contains("\"type\":\"object\""));
        assertTrue("Schema should describe customer and items: " + schema,
            schema.contains("\"customer\"") && schema.contains("\"items\""));
        // Nested record (Item) inside the array should also be an object.
        assertTrue("Schema should describe nested Item fields: " + schema,
            schema.contains("\"qty\""));
    }

    /** */
    public void testCoercionAcceptsMap() {
        Map<String, Object> orderArg = Map.of(
            "customer", "Alice",
            "items", List.of(Map.of("name", "Book", "qty", 2)));
        Tool tool = AnnotatedTools.from(new TestTools()).get(0);
        ToolResult result = tool.execute(Map.of("order", orderArg), null);
        assertTrue(result.text().startsWith("ok:Alice:1"));
    }

    /** */
    public void testCoercionAcceptsStringifiedJson() {
        // Some LLMs stringify nested args. We must handle that.
        String stringifiedOrder = "{\"customer\":\"Bob\",\"items\":[{\"name\":\"Pen\",\"qty\":5}]}";
        Tool tool = AnnotatedTools.from(new TestTools()).get(0);
        ToolResult result = tool.execute(Map.of("order", stringifiedOrder), null);
        assertTrue("Expected ok:Bob:1, got " + result.text(),
            result.text().startsWith("ok:Bob:1"));
    }

    /** Tools that take a map and a list of records, the shapes a model stringifies. */
    public static class FieldTools {

        @ToolMethod(description = "Set fields", marking = AnswerMarking.NONE)
        public String set(@P("the fields") Map<String, Object> fields) {
            return "fields:" + fields.get("definition");
        }

        @ToolMethod(description = "Submit orders", marking = AnswerMarking.NONE)
        public String orders(@P("the orders") List<Order> orders) {
            return "orders:" + orders.get(0).customer();
        }
    }

    /**
     * A stringified value whose German quote is closed with a plain quotation mark is read with
     * the typographic closing mark: the JSON is broken only by that mark.
     */
    public void testAQuoteClosedByAPlainMarkIsRead() {
        Tool tool = AnnotatedTools.from(new FieldTools()).get(0);
        String broken = "{\"definition\": \"Der \u201EBericht\" kommt montags.\", \"kind\": \"INFO\"}";

        ToolResult result = tool.execute(Map.of("fields", broken), null);

        assertEquals("fields:Der \u201EBericht\u201C kommt montags.", result.text());
    }

    /** The same inside a list of records, and for an English opening mark. */
    public void testAQuoteInAListOfRecordsIsRead() {
        Tool tool = AnnotatedTools.from(new FieldTools()).get(1);
        String broken = "[{\"customer\": \"The \u201Cbig\" shop\", \"items\": []}]";

        ToolResult result = tool.execute(Map.of("orders", broken), null);

        assertEquals("orders:The \u201Cbig\u201D shop", result.text());
    }

    /** A text that is no JSON for another reason says where it breaks, not only its type. */
    public void testATextThatIsNoJsonNamesTheFault() {
        Tool tool = AnnotatedTools.from(new FieldTools()).get(0);

        try {
            tool.execute(Map.of("fields", "{\"definition\": \"x\" \"kind\": 1}"), null);
            fail("A text that is no JSON was taken.");
        } catch (ToolArgumentCoercionException ex) {
            assertTrue(ex.getMessage(), ex.getMessage().contains("no valid JSON: "));
            assertTrue(ex.getMessage(), ex.getMessage().contains("column"));
            assertTrue(ex.getMessage(), ex.getMessage().contains("not as a string"));
        }
    }

    /** Valid JSON is read as it is: a plain mark that ends a string after an open quote stays. */
    public void testValidJsonIsNotRepaired() {
        Tool tool = AnnotatedTools.from(new FieldTools()).get(0);

        ToolResult result = tool.execute(Map.of("fields", "{\"definition\": \"\u201Eopen\"}"), null);

        assertEquals("fields:\u201Eopen", result.text());
    }

    /** Proves each element in a {@code List<Record>} is coerced, not left as a raw Map. */
    public void testListRecordCoercionWithMultipleElements() {
        Map<String, Object> orderArg = Map.of(
            "customer", "Carol",
            "items", List.of(
                Map.of("name", "Pen", "qty", 3),
                Map.of("name", "Notebook", "qty", 7),
                Map.of("name", "Eraser", "qty", 1)));
        Tool tool = AnnotatedTools.from(new TestTools()).get(0);
        ToolResult result = tool.execute(Map.of("order", orderArg), null);
        assertEquals("ok:Carol:3", result.text());
    }

    /** Tools whose group and mode the annotation declares, and one that declares neither. */
    public static class GroupedTools {

        @ToolMethod(description = "Read data", mode = ToolMode.READ, group = ToolGroups.DATA_READ)
        public String listThings() {
            return "";
        }

        @ToolMethod(description = "Forgot to say")
        public String unclassified() {
            return "";
        }
    }

    /**
     * The group declared on {@code @ToolMethod} reaches {@link Tool#group()}.
     *
     * <p>
     * The whole role-to-tool policy is decided on this value, so a broken hand-off here would silently
     * make every annotated tool ungrouped - which denies it. Worth pinning.
     * </p>
     */
    public void testDeclaredGroupReachesTheTool() {
        Tool listThings = byName(AnnotatedTools.from(new GroupedTools()), "listThings");

        assertEquals(ToolGroups.DATA_READ, listThings.group());
    }

    /** A tool that declares no group is ungrouped, which is what denies it by default. */
    public void testUndeclaredGroupIsEmpty() {
        Tool unclassified = byName(AnnotatedTools.from(new GroupedTools()), "unclassified");

        assertEquals("", unclassified.group());
    }

	/** Tools taking files. */
	public static class FileTools {

		/** Reports the file it was handed. */
		@ToolMethod(description = "Reads a file", mode = ToolMode.READ, marking = AnswerMarking.NONE)
		public String readFile(@P("the document") BinaryData file) throws IOException {
			return describe(file);
		}

		/** Reports the files it was handed. */
		@ToolMethod(description = "Reads files", mode = ToolMode.READ, marking = AnswerMarking.NONE)
		public String readFiles(List<BinaryData> files) throws IOException {
			StringBuilder result = new StringBuilder();
			for (BinaryData file : files) {
				result.append(describe(file)).append(';');
			}
			return result.toString();
		}

		private static String describe(BinaryData file) throws IOException {
			try (InputStream in = file.getStream()) {
				return file.getName() + "|" + file.getContentType() + "|"
					+ new String(in.readAllBytes(), StandardCharsets.UTF_8);
			}
		}
	}

	/** A context that resolves the identifiers of the files it was given and no others. */
	private record FileContext(Map<String, BinaryData> files) implements ToolExecutionContext {

		@Override
		public ProgressReporter progressReporter() {
			return ProgressReporter.NOOP;
		}

		@Override
		public CancellationToken cancellationToken() {
			return CancellationToken.UNCANCELLABLE;
		}

		@Override
		public BinaryData resolveFile(String id) {
			BinaryData result = files().get(id);
			if (result == null) {
				throw new IllegalArgumentException("Object with TID '" + id + "' not found");
			}
			return result;
		}
	}

	private static final String FILE_ID = "AgentFile:1";

	private static BinaryData textFile() {
		return BinaryDataFactory.createBinaryData("Hello".getBytes(StandardCharsets.UTF_8), "text/plain",
			"hello.txt");
	}

	/** The model is asked for the identifier of a file, and told so. */
	public void testFileParameterIsDeclaredAsAnIdentifier() {
		String schema = byName(AnnotatedTools.from(new FileTools()), "readFile").schema().inputSchemaJson();

		assertTrue(schema, schema.contains("\"file\":{\"type\":\"string\""));
		assertTrue(schema, schema.contains("the document"));
		assertTrue(schema, schema.contains("carrying the file"));
	}

	/** The identifier reaches the method as the file, with name, content type and content. */
	public void testFileIsResolved() {
		Tool tool = byName(AnnotatedTools.from(new FileTools()), "readFile");

		ToolResult result = tool.execute(Map.of("file", FILE_ID), new FileContext(Map.of(FILE_ID, textFile())));

		assertEquals("hello.txt|text/plain|Hello", result.text());
	}

	/** A list of identifiers reaches the method as a list of files. */
	public void testListOfFilesIsResolved() {
		Tool tool = byName(AnnotatedTools.from(new FileTools()), "readFiles");

		ToolResult result = tool.execute(Map.of("files", List.of(FILE_ID, FILE_ID)),
			new FileContext(Map.of(FILE_ID, textFile())));

		assertEquals("hello.txt|text/plain|Hello;hello.txt|text/plain|Hello;", result.text());
	}

	/** A caller that already holds the file passes it through, without a context to ask. */
	public void testFileIsPassedThrough() {
		Tool tool = byName(AnnotatedTools.from(new FileTools()), "readFile");

		assertEquals("hello.txt|text/plain|Hello", tool.execute(Map.of("file", textFile()), null).text());
	}

	/** An identifier naming no file is refused before the method runs, with the reason. */
	public void testUnknownFileIsRefused() {
		Tool tool = byName(AnnotatedTools.from(new FileTools()), "readFile");
		try {
			tool.execute(Map.of("file", "AgentFile:404"), new FileContext(Map.of()));
			fail("An identifier that names no file must be refused.");
		} catch (ToolArgumentCoercionException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains("AgentFile:404"));
			assertTrue(expected.getMessage(), expected.getMessage().contains("not found"));
		}
	}

	/** Without a principal to check the read for, no file is resolved. */
	public void testFileNeedsAPrincipal() {
		Tool tool = byName(AnnotatedTools.from(new FileTools()), "readFile");
		try {
			tool.execute(Map.of("file", FILE_ID), null);
			fail("No context, no principal.");
		} catch (IllegalStateException expected) {
			assertTrue(expected.getMessage(), expected.getMessage().contains("context"));
		}
	}

    private static Tool byName(List<Tool> tools, String name) {
        for (Tool tool : tools) {
            if (name.equals(tool.name())) {
                return tool;
            }
        }
        throw new AssertionError("No tool '" + name + "' among " + tools.size() + " scanned.");
    }

	/**
	 * Suite providing the resources the refusals are resolved with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(AnnotatedToolsTest.class, ResourcesModule.Module.INSTANCE));
	}
}
