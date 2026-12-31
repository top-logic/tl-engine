/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.service.openapi.server.layout;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.equal.ConfigEquality;
import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.servlet.EventStreamWriter;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.config.dom.Expr;
import com.top_logic.model.util.TLModelPartRef;
import com.top_logic.service.openapi.common.document.MediaTypeObject;
import com.top_logic.service.openapi.common.document.OpenapiDocument;
import com.top_logic.service.openapi.common.document.OperationObject;
import com.top_logic.service.openapi.server.OpenApiServer;
import com.top_logic.service.openapi.server.conf.OperationByMethod;
import com.top_logic.service.openapi.server.conf.OperationResponse;
import com.top_logic.service.openapi.server.parameter.ParameterFormat;
import com.top_logic.service.openapi.server.layout.ImportOpenAPIServer;
import com.top_logic.service.openapi.server.layout.OpenAPIExporter;
import com.top_logic.service.openapi.server.stream.ChangeEventSource;
import com.top_logic.service.openapi.server.stream.DueDateEventSource;
import com.top_logic.service.openapi.server.stream.EventStreamMethodBuilder;

/**
 * Test for the description of an event stream by {@link OpenAPIExporter} and its import by
 * {@link ImportOpenAPIServer}.
 */
@SuppressWarnings("javadoc")
public class TestOpenAPIEventStreamRoundTrip extends BasicTestCase {

	private static final String DESCRIPTION = "Sends events.\n\nWith details.";

	private static final String EVENTS = "* `ticket`: A ticket was changed.\n* `due`\n* `reset`: Load again.";

	private static final String SCHEMA = "{\"type\":\"object\",\"properties\":{\"id\":{\"type\":\"integer\"}}}";

	/** The description shows the events to programs and to readers. */
	public void testExport() throws Exception {
		OpenapiDocument document = TestOpenAPIVariableNameRoundTrip.parse(TestOpenAPIVariableNameRoundTrip.export(server()));
		assertEquals(OpenapiDocument.VERSION_3_2_0, document.getOpenapi());

		OperationObject operation = document.getPaths().get(TestOpenAPIVariableNameRoundTrip.PATH).getPost();
		assertEquals(DESCRIPTION + "\n\n" + EVENTS, operation.getDescription());
		assertEquals(Set.of("200"), operation.getResponses().keySet());

		MediaTypeObject content = operation.getResponses().get("200").getContent().get(EventStreamWriter.CONTENT_TYPE);
		assertEquals("event: ticket\nid: 42\ndata: {\"id\":17}\n\nevent: due\nid: 42\ndata: {}\n\n",
			JSON.fromString(content.getExample()));

		Map<?, ?> schema = (Map<?, ?>) JSON.fromString(content.getItemSchema());
		assertEquals(List.of("event", "id", "data"), schema.get("required"));
		List<?> variants = (List<?>) schema.get("oneOf");
		assertEquals(3, variants.size());
		assertVariant("ticket", "A ticket\n\twas changed.", JSON.fromString(SCHEMA), variants.get(0));
		assertVariant("due", null, null, variants.get(1));
		assertVariant("reset", "Load again.", Map.of("type", "object"), variants.get(2));
	}

	private static void assertVariant(String name, String description, Object schema, Object variant) {
		Map<?, ?> actual = (Map<?, ?>) variant;
		assertEquals(description, actual.get("description"));
		Map<?, ?> properties = (Map<?, ?>) actual.get("properties");
		assertEquals(Map.of("const", name), properties.get("event"));
		Map<?, ?> data = (Map<?, ?>) properties.get("data");
		assertEquals("string", data.get("type"));
		assertEquals("application/json", data.get("contentMediaType"));
		assertEquals(schema, data.get("contentSchema"));
	}

	/** Without an event stream, the version is unchanged. */
	public void testExportWithoutStream() throws Exception {
		OpenApiServer.Config<?> server = TestOpenAPIVariableNameRoundTrip.server();
		TestOpenAPIVariableNameRoundTrip.operation(server).setDescription(DESCRIPTION);
		String json = TestOpenAPIVariableNameRoundTrip.export(server);
		OpenapiDocument document = TestOpenAPIVariableNameRoundTrip.parse(json);
		assertEquals(OpenapiDocument.VERSION_3_0_3, document.getOpenapi());
		assertEquals(DESCRIPTION,
			document.getPaths().get(TestOpenAPIVariableNameRoundTrip.PATH).getPost().getDescription());
		assertFalse(json.contains(MediaTypeObject.ITEM_SCHEMA));
	}

	/** An exported event stream is imported completely, and nothing is added with each export. */
	public void testRoundTrip() throws Exception {
		OpenApiServer.Config<?> server = server();
		String json = TestOpenAPIVariableNameRoundTrip.export(server);
		OperationByMethod imported =
			TestOpenAPIVariableNameRoundTrip.importedOperation(TestOpenAPIVariableNameRoundTrip.parse(json));
		OperationByMethod original = server.getPaths().get(0).getOperations().values().iterator().next();
		assertEquals(DESCRIPTION, imported.getDescription());
		assertEquals(Map.of(), imported.getResponses());
		assertTrue(ConfigEquality.INSTANCE_ALL_BUT_DERIVED.equals(original.getImplementation(),
			imported.getImplementation()));
	}

	/** An operation without own text does not get the generated one. */
	public void testRoundTripWithoutDescription() throws Exception {
		OpenApiServer.Config<?> server = server();
		OperationByMethod operation = server.getPaths().get(0).getOperations().values().iterator().next();
		operation.setDescription("");
		OpenapiDocument document =
			TestOpenAPIVariableNameRoundTrip.parse(TestOpenAPIVariableNameRoundTrip.export(server));
		assertEquals(EVENTS,
			document.getPaths().get(TestOpenAPIVariableNameRoundTrip.PATH).getPost().getDescription());
		assertEquals("", StringServices
			.nonNull(TestOpenAPIVariableNameRoundTrip.importedOperation(document).getDescription()));
	}

	/** Configured responses are kept, the content of the successful one is the stream. */
	public void testOtherResponses() throws Exception {
		OpenApiServer.Config<?> server = server();
		OperationByMethod operation = server.getPaths().get(0).getOperations().values().iterator().next();
		addResponse(operation, "200", "The events.");
		addResponse(operation, "429", "Too many.");
		OpenapiDocument document =
			TestOpenAPIVariableNameRoundTrip.parse(TestOpenAPIVariableNameRoundTrip.export(server));
		OperationObject exported = document.getPaths().get(TestOpenAPIVariableNameRoundTrip.PATH).getPost();
		assertEquals(Set.of("200", "429"), exported.getResponses().keySet());
		assertEquals("The events.", exported.getResponses().get("200").getDescription());
		assertEquals(Set.of(EventStreamWriter.CONTENT_TYPE), exported.getResponses().get("200").getContent().keySet());

		OperationByMethod imported = TestOpenAPIVariableNameRoundTrip.importedOperation(document);
		assertEquals(Set.of("200", "429"), imported.getResponses().keySet());
		assertEquals("The events.", imported.getResponses().get("200").getDescription());
	}

	/** A foreign description with an event stream is imported like before. */
	public void testForeignStream() throws Exception {
		String json = TestOpenAPIVariableNameRoundTrip.export(server());
		OpenapiDocument document = TestOpenAPIVariableNameRoundTrip.parse(json.replace("x-tl-implementation", "x-other"));
		List<ResKey> warnings = new ArrayList<>();
		OperationByMethod imported = TestOpenAPIVariableNameRoundTrip.importedOperation(document, warnings);
		assertEquals(DESCRIPTION + "\n\n" + EVENTS, imported.getDescription());
		assertEquals(Set.of("200"), imported.getResponses().keySet());
	}

	private static void addResponse(OperationByMethod operation, String code, String description) {
		OperationResponse response = TypedConfiguration.newConfigItem(OperationResponse.class);
		response.setResponseCode(code);
		response.setDescription(description);
		response.setFormat(ParameterFormat.OBJECT);
		operation.getResponses().put(code, response);
	}

	private static OpenApiServer.Config<?> server() throws ConfigurationException {
		OpenApiServer.Config<?> server = TestOpenAPIVariableNameRoundTrip.server();
		OperationByMethod operation = TestOpenAPIVariableNameRoundTrip.operation(server);
		operation.setDescription(DESCRIPTION);

		EventStreamMethodBuilder.Config stream = TypedConfiguration.newConfigItem(EventStreamMethodBuilder.Config.class);
		stream.setReplayDuration(3_600_000);
		stream.setResetDescription("Load again.");
		ChangeEventSource.Config changes = TypedConfiguration.newConfigItem(ChangeEventSource.Config.class);
		changes.setName("ticket");
		changes.setDescription("A ticket\n\twas changed.");
		changes.setTypes(List.of(TLModelPartRef.ref("my.module:Ticket")));
		changes.setContent(expr("ticket -> change -> {'id': 17}"));
		changes.setSchema(SCHEMA);
		changes.setExample("{\"id\": 17}");
		stream.getSources().add(changes);

		DueDateEventSource.Config dates = TypedConfiguration.newConfigItem(DueDateEventSource.Config.class);
		dates.setName("due");
		dates.setObjects(expr("all(`my.module:Ticket`)"));
		dates.setDate(expr("ticket -> $ticket.get(`my.module:Ticket#due`)"));
		dates.setContent(expr("ticket -> 'x'"));
		stream.getSources().add(dates);

		operation.setImplementation(stream);
		return server;
	}

	private static Expr expr(String source) throws ConfigurationException {
		return ExprFormat.INSTANCE.getValue(null, source);
	}

	/** Suite of the tests. */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestOpenAPIEventStreamRoundTrip.class));
	}

}
