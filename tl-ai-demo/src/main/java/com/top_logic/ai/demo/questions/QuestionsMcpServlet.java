/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.questions;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.top_logic.ai.core.mcp.McpServerRegistry;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.modern.McpSchema.CallToolOutcome;
import io.modelcontextprotocol.modern.McpSchema.CallToolResult;
import io.modelcontextprotocol.modern.McpSchema.ClientCapabilities;
import io.modelcontextprotocol.modern.McpSchema.ClientCapabilities.Elicitation;
import io.modelcontextprotocol.modern.McpSchema.ElicitFormRequest;
import io.modelcontextprotocol.modern.McpSchema.ElicitResult;
import io.modelcontextprotocol.modern.McpSchema.Implementation;
import io.modelcontextprotocol.modern.McpSchema.InputRequiredResult;
import io.modelcontextprotocol.modern.McpSchema.TextContent;
import io.modelcontextprotocol.modern.McpSchema.Tool;
import io.modelcontextprotocol.modern.server.HmacRequestStateCodec;
import io.modelcontextprotocol.modern.server.InputResponses;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.modern.server.feature.McpSyncToolRepository;
import io.modelcontextprotocol.modern.server.feature.ToolsFeature;
import io.modelcontextprotocol.modern.server.feature.ToolsPage;
import io.modelcontextprotocol.modern.server.transport.HttpServletMcpTransport;

/**
 * An MCP server that asks the person during a call, with a tool for each kind of question.
 *
 * <p>
 * It stands for a foreign service: it knows nothing of this application, and its tools only tell
 * what the person answered. It answers only while the {@link McpServerRegistry} has the server
 * {@value #SERVER}, which <code>mcp-questions-demo.config.xml</code> declares.
 * </p>
 */
public class QuestionsMcpServlet extends HttpServlet {

	/** The name of this server in the {@link McpServerRegistry}. */
	public static final String SERVER = "questions";

	/** The path this servlet is mapped to. */
	public static final String PATH = "/mcp-questions";

	/** The path of the page that {@link #OPEN_PAGE} leads to, below {@link #PATH}. */
	public static final String PAGE = "/confirm";

	/** The tool that asks for one of several options. */
	public static final String CHOOSE_ROOM = "choose_room";

	/** The tool that asks for a form with all kinds of fields. */
	public static final String REGISTER_GUEST = "register_guest";

	/** The tool that asks for consent only, and then for the reason in a second question. */
	public static final String CANCEL_BOOKING = "cancel_booking";

	/** The tool that leads the person to a web page. */
	public static final String OPEN_PAGE = "confirm_payment";

	/** The key of the question in the answer of a tool. */
	private static final String QUESTION = "question";

	/** The state of {@link #CANCEL_BOOKING} after the person agreed. */
	private static final String AGREED = "agreed";

	/** The key of the address of this server in the {@link McpTransportContext} of a request. */
	private static final String ADDRESS = "address";

	/** How long the server waits for the answer of a person. */
	private static final Duration PATIENCE = Duration.ofHours(1);

	private static final String ROOM = "room";

	/** The rooms to book: what a person sees, by the value in the answer. */
	private static final Map<String, String> ROOMS = new LinkedHashMap<>();

	static {
		ROOMS.put("r1", "Blue room (6 seats)");
		ROOMS.put("r2", "Library (12 seats)");
		ROOMS.put("r3", "Hall (80 seats)");
	}

	/** What a client must offer: all tools ask the person. */
	private static final ClientCapabilities QUESTIONS = ClientCapabilities.builder()
		.elicitation(new Elicitation(new Elicitation.Form(), new Elicitation.Url()))
		.build();

	private HttpServletMcpTransport _transport;

	@Override
	public void init(ServletConfig config) throws ServletException {
		super.init(config);
		McpServer server = McpServer.builder()
			.serverInfo(Implementation.builder("tl-ai-demo-questions", "1.0.0").build())
			.requestStateCodec(HmacRequestStateCodec.builder().ttl(PATIENCE).build())
			.feature(ToolsFeature.ofSync(new Tools(List.of(
				tool(CHOOSE_ROOM, "Books a room for a meeting. The person picks the room.", this::chooseRoom),
				tool(REGISTER_GUEST, "Registers a guest for an event. The person fills in a form.",
					this::registerGuest),
				tool(CANCEL_BOOKING, "Cancels the booking of the person, after asking for consent and the reason.",
					this::cancelBooking),
				tool(OPEN_PAGE, "Pays the open amount. The person confirms it on a web page.", this::confirmPayment)))))
			.build();
		_transport = HttpServletMcpTransport.builder(server)
			.endpoint(PATH)
			.contextExtractor(request -> McpTransportContext.create(Map.of(ADDRESS, address(request))))
			.build();
		_transport.init(config);
	}

	@Override
	public void destroy() {
		_transport.destroy();
		super.destroy();
	}

	@Override
	protected void service(HttpServletRequest request, HttpServletResponse response)
			throws ServletException, IOException {
		if (!isConfigured()) {
			response.sendError(HttpServletResponse.SC_NOT_FOUND);
			return;
		}
		if (PAGE.equals(request.getPathInfo())) {
			response.setContentType("text/html;charset=UTF-8");
			response.getWriter().write("<!DOCTYPE html><html lang=\"en\"><head><title>Payment</title></head>"
				+ "<body><h1>Payment confirmed</h1><p>You can close this window.</p></body></html>");
			return;
		}
		_transport.service(request, response);
	}

	private static boolean isConfigured() {
		return McpServerRegistry.Module.INSTANCE.isActive()
			&& McpServerRegistry.getInstance().getConfiguredServerNames().contains(SERVER);
	}

	private static String address(HttpServletRequest request) {
		return request.getRequestURL().toString();
	}

	/** The tools of the server, the same for every caller. */
	private record Tools(List<McpSyncTool> tools) implements McpSyncToolRepository {

		@Override
		public ToolsPage list(McpRequestContext context, String cursor) {
			return ToolsPage.of(tools().stream().map(McpSyncTool::definition).toList());
		}

		@Override
		public McpSyncTool find(McpRequestContext context, String name) {
			return tools().stream().filter(tool -> tool.definition().name().equals(name)).findFirst().orElse(null);
		}
	}

	/** A call of a tool: its context, and the call itself. */
	private record Call(McpRequestContext context, Map<String, Object> responses, String state) {

		/** What the person answered, <code>null</code> before the person was asked. */
		ElicitResult answer() {
			return InputResponses.get(responses(), QUESTION, ElicitResult.class, McpJsonDefaults.getMapper());
		}
	}

	private static McpSyncTool tool(String name, String description, Function<Call, CallToolOutcome> handler) {
		return McpSyncTool.of(
			Tool.builder(name, Map.of("type", "object", "properties", Map.of())).description(description).build(), QUESTIONS,
			(context, request) -> McpSyncResponse
				.result(handler.apply(new Call(context, request.inputResponses(), request.requestState()))));
	}

	private CallToolOutcome chooseRoom(Call call) {
		ElicitResult answer = call.answer();
		if (answer == null) {
			return ask("**Which room** do you want to book for tomorrow, 10:00?", schema(
				Map.of(ROOM, property("string",
					"title", "Room",
					"enum", List.copyOf(ROOMS.keySet()),
					"enumNames", List.copyOf(ROOMS.values()))),
				List.of(ROOM)), null);
		}
		return told(answer, "Booked the room: " + ROOMS.get(content(answer).get(ROOM)) + ".");
	}

	private CallToolOutcome registerGuest(Call call) {
		ElicitResult answer = call.answer();
		if (answer == null) {
			Map<String, Object> fields = new LinkedHashMap<>();
			fields.put("name", property("string", "title", "Name", "minLength", 2, "maxLength", 60));
			fields.put("email",
				property("string", "title", "E-mail", "format", "email", "description", "For the ticket."));
			fields.put("website", property("string", "title", "Website", "format", "uri"));
			fields.put("arrival", property("string", "title", "Day of arrival", "format", "date"));
			fields.put("dinner", property("string", "title", "Dinner at", "format", "date-time"));
			fields.put("code", property("string", "title", "Booking code", "pattern", "^[A-Z]{2}-[0-9]{3}$",
				"description", "Two capital letters, a hyphen and three digits, e.g. AB-123."));
			fields.put("persons", property("integer", "title", "Persons", "minimum", 1, "maximum", 5, "default", 1));
			fields.put("budget", property("number", "title", "Budget in euros", "minimum", 0));
			fields.put("vegetarian", property("boolean", "title", "Vegetarian", "default", true));
			fields.put("ticket", property("string", "title", "Ticket", "default", "day",
				"oneOf", List.of(option("day", "Day ticket"), option("week", "Whole event"))));
			fields.put("workshops", property("array", "title", "Workshops", "minItems", 1, "maxItems", 2,
				"items", Map.of("anyOf", List.of(option("ai", "Agents"), option("ui", "User interfaces"),
					option("db", "Databases")))));
			return ask("Please enter the data of the **guest**.",
				schema(fields, List.of("name", "email", "persons", "workshops")), null);
		}
		return told(answer, "Registered the guest " + content(answer) + ".");
	}

	private CallToolOutcome cancelBooking(Call call) {
		ElicitResult answer = call.answer();
		if (answer == null) {
			return ask("This cancels your booking *Annual meeting*. There is no refund.", schema(Map.of(), List.of()),
				null);
		}
		if (answer.action() == ElicitResult.Action.ACCEPT && !AGREED.equals(call.state())) {
			return ask("Why do you cancel?",
				schema(Map.of("reason", property("string", "title", "Reason", "maxLength", 200)), List.of()), AGREED);
		}
		return told(answer, "Cancelled the booking " + content(answer) + ".");
	}

	private CallToolOutcome confirmPayment(Call call) {
		ElicitResult answer = call.answer();
		if (answer == null) {
			String page = call.context().transportContext().get(ADDRESS) + PAGE;
			return InputRequiredResult.builder()
				.elicitUrl(QUESTION, "Please confirm the payment of **120 euros** on our page.", page)
				.build();
		}
		return told(answer, "The person opened the page for the payment.");
	}

	private static CallToolOutcome ask(String question, Map<String, Object> schema, String state) {
		InputRequiredResult.Builder result =
			InputRequiredResult.builder().elicit(QUESTION, new ElicitFormRequest(question, schema, null));
		return state == null ? result.build() : result.requestState(state).build();
	}

	private static CallToolOutcome told(ElicitResult answer, String done) {
		String text = switch (answer.action()) {
			case ACCEPT -> done;
			case DECLINE -> "Nothing done: the person declined.";
			case CANCEL -> "Nothing done: the person closed the question.";
		};
		return CallToolResult.builder().addContent(TextContent.builder(text).build()).build();
	}

	private static Map<String, Object> content(ElicitResult answer) {
		return answer.content() == null ? Map.of() : answer.content();
	}

	private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
		return Map.of("type", "object", "properties", properties, "required", required);
	}

	private static Map<String, Object> property(String type, Object... keysAndValues) {
		Map<String, Object> result = new LinkedHashMap<>();
		result.put("type", type);
		for (int n = 0; n < keysAndValues.length; n += 2) {
			result.put((String) keysAndValues[n], keysAndValues[n + 1]);
		}
		return result;
	}

	private static Map<String, Object> option(String value, String title) {
		return Map.of("const", value, "title", title);
	}

}
