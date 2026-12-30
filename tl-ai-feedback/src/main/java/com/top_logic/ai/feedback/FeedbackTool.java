/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.execution.ExecutionHandle;
import com.top_logic.ai.core.execution.model.AgentFile;
import com.top_logic.ai.core.execution.model.AgentSession;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.tools.registry.ToolDescriptions;
import com.top_logic.ai.feedback.Submission.Attachment;
import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolExecutionContext;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.ai.tool.api.UntrustedEnvelope;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.AttachmentName;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * Tools that report problems and wishes of the user to the issue tracker of the application, see
 * {@link FeedbackService}.
 *
 * <p>
 * A person confirms every issue and every comment. What the person is shown is prepared as a
 * {@link Submission}, and exactly this is sent afterwards: the text with the line naming the user, and
 * a copy of each file. A call nobody was shown is refused.
 * </p>
 *
 * <p>
 * Only files of the running conversation that the user may read are attached. Whether an issue is
 * filed is not left to the search of the agent: the {@link DuplicateSearch} runs before the user is
 * asked and again before the issue is filed.
 * </p>
 */
public class FeedbackTool {

	/** The longest title of an issue. */
	static final int MAX_TITLE = 200;

	/** How many files of the conversation a call attaches at most. */
	static final int MAX_FILES = 10;

	/** How many issues a search answers with. */
	static final int SEARCH_LIMIT = 20;

	/** How much of the text of an issue a search shows. */
	private static final int MAX_EXCERPT = 600;

	private static final String NOT_SHOWN = "Nothing was sent: the user was not shown what this call sends.";

	private static final String NOTHING_FOUND = "No issues found.";

	private static final String SINGLE_WORDS = "The issue tracker may have searched for the words next to each other. "
		+ "Search for one word at a time before you conclude that there is no such issue.";

	private static final String DONE = "\nThis is done: the user has confirmed it on the card, and nothing waits for a "
		+ "confirmation any more.";

	private static final String TITLE_DESCRIPTION = "The title: one line, naming the problem or wish itself.";

	private static final String TEXT_DESCRIPTION = "The complete text in the language of the user, as plain "
		+ "sentences. It is sent exactly as written here; a line naming the user is added.";

	private static final String FILES_DESCRIPTION =
		"TIDs of files the user attached to this chat, e.g. a screenshot. Only files of this chat are possible. A file "
			+ "is sent only if it is listed here; naming it in the text attaches nothing. An empty list for none.";

	private static final String LOG_DESCRIPTION = "Whether to attach the log of the chat. true only if you have told the "
		+ "user in this chat, in the language of the user, that the log contains the whole conversation, your thinking and "
		+ "the results of all tools, possibly confidential, and the user agreed to it.";

	private static final String LINK_FOR_THE_ANSWER = "\nLink for your answer, copy it unchanged: ";

	private final Supplier<FeedbackService> _service;

	/** What the user is or was asked about, by run; a run asks one question of these tools at a time. */
	private final Map<ExecutionHandle, Submission> _prepared = new WeakHashMap<>();

	/**
	 * Creates a {@link FeedbackTool}.
	 */
	public FeedbackTool() {
		this(() -> FeedbackService.Module.INSTANCE.isActive() ? FeedbackService.getInstance() : null);
	}

	/**
	 * Creates a {@link FeedbackTool} with the given service.
	 *
	 * @param service
	 *        Answers <code>null</code>, if there is no service.
	 */
	FeedbackTool(Supplier<FeedbackService> service) {
		_service = service;
	}

	/**
	 * Why nothing can be reported, <code>null</code> if it can.
	 */
	public String unavailable(ToolExecutionContext context) {
		FeedbackService service = _service.get();
		ResKey problem = service == null ? I18NConstants.NO_TRACKER : service.problem();
		return problem == null ? null : ToolDescriptions.englishPlainText(problem);
	}

	/**
	 * Searches the issues.
	 */
	@ToolMethod(
		description = {
			"Searches the issues of this application's issue tracker, open and closed ones, newest first, and returns "
				+ "number, title, state, link (Markdown to copy unchanged) and the beginning of the text of each.",
			"Use it before filing an issue, with different words for the same subject, and to answer whether a problem "
				+ "is known or solved." },
		mode = ToolMode.READ,
		group = ToolGroups.FEEDBACK,
		marking = AnswerMarking.TOOL,
		unavailable = "unavailable")
	public ToolResult searchIssues(
			@P("What title or text of the issue contain: one word, or words that stand next to each other. Many issue "
				+ "trackers do not find words that stand apart.") String text,
			@P(value = "Only issues in this state: OPEN or CLOSED. Omit for both.", required = false) IssueState state,
			@P(value = "The page of the result, starting with 1.", required = false) Integer page,
			ToolExecutionContext context) {
		String problem = unavailable(context);
		if (problem != null) {
			return ToolResult.failure(problem);
		}
		if (isBlank(text)) {
			return ToolResult.failure("Give the text to search for.");
		}
		try {
			IssueTracker issues = _service.get().issues();
			List<Issue> found = issues.search(text.strip(), state, page == null ? 1 : Math.max(1, page.intValue()),
				SEARCH_LIMIT);
			if (found.isEmpty()) {
				return ToolResult.of(NOTHING_FOUND
					+ (text.strip().contains(" ") ? " " + SINGLE_WORDS : ""));
			}
			String more = found.size() < SEARCH_LIMIT ? "" : "\nThere may be more on the next page.";
			return ToolResult.of(UntrustedEnvelope.ISSUES.wrap(issues.name(),
				found.stream().map(FeedbackTool::describe).collect(Collectors.joining("\n\n"))) + more);
		} catch (TopLogicException ex) {
			return ToolResult.failure(failure(ex));
		}
	}

	/**
	 * Files an issue.
	 */
	@ToolMethod(
		description = {
			"Files a new issue in this application's issue tracker. The user is shown the complete issue and confirms it.",
			"Search with searchIssues first. The server searches again and refuses the call as long as it finds an issue "
				+ "that is not listed in otherSubjects. If such an issue is about the same subject, do not file a new "
				+ "one: offer a comment on it." },
		mode = ToolMode.EXTERNAL,
		group = ToolGroups.FEEDBACK,
		marking = AnswerMarking.TOOL,
		confirmEveryCall = true,
		concurrencySafe = false,
		unavailable = "unavailable",
		check = "checkCreate",
		commitMessage = "createMessage",
		preview = "previewCreate")
	public ToolResult createIssue(
			@P(TITLE_DESCRIPTION) String title,
			@P(TEXT_DESCRIPTION) String text,
			@P("One to three terms by which an existing issue on the same subject would be found.") List<String> searchTexts,
			@P(value = "Numbers of issues found that you read and that are about another subject.",
				required = false) List<Integer> otherSubjects,
			@P(FILES_DESCRIPTION) List<AgentFile> files,
			@P(LOG_DESCRIPTION) Boolean attachSessionLog,
			ToolExecutionContext context) {
		Submission submission = takePrepared(context);
		String refusal = unavailable(context);
		if (refusal == null && submission == null) {
			refusal = NOT_SHOWN;
		}
		if (refusal != null) {
			return ToolResult.failure(refusal);
		}
		IssueTracker issues = _service.get().issues();
		Issue created;
		try {
			String duplicates = duplicates(issues, title, searchTexts, otherSubjects);
			if (duplicates != null) {
				return ToolResult.failure(duplicates);
			}
		} catch (TopLogicException ex) {
			return ToolResult.failure("No issue was filed. " + failure(ex));
		}
		try {
			created = issues.create(title.strip(), submission.text(), List.of());
		} catch (TopLogicException ex) {
			return ToolResult.failure("The issue tracker did not confirm the issue. Search for its title before you try "
				+ "again, it may have been filed. " + failure(ex));
		}
		return ToolResult.of("Issue " + created.number() + " was filed." + LINK_FOR_THE_ANSWER + link(created)
			+ attach(issues, created.number(), submission.files()) + DONE);
	}

	/**
	 * Refuses a call of {@link #createIssue} nobody has to be asked about.
	 */
	public String checkCreate(String title, String text, List<String> searchTexts, List<Integer> otherSubjects,
			List<AgentFile> files, Boolean attachSessionLog, ToolExecutionContext context) {
		if (isBlank(title) || title.strip().length() > MAX_TITLE
			|| title.strip().chars().anyMatch(Character::isISOControl)) {
			return "The title must be one line of at most " + MAX_TITLE + " characters.";
		}
		if (searchTexts == null || searchTexts.stream().allMatch(FeedbackTool::isBlank)) {
			return "Give at least one search text by which an existing issue on the same subject would be found.";
		}
		String refusal = checkSubmission(text, files, attachSessionLog, context);
		if (refusal != null) {
			return refusal;
		}
		try {
			IssueTracker issues = _service.get().issues();
			String unsupported = checkAttachments(issues, files, attachSessionLog);
			return unsupported != null ? unsupported : duplicates(issues, title, searchTexts, otherSubjects);
		} catch (TopLogicException ex) {
			return failure(ex);
		}
	}

	/**
	 * The heading of the question whether to run {@link #createIssue}.
	 */
	public ResKey createMessage(String title, String text, List<String> searchTexts, List<Integer> otherSubjects,
			List<AgentFile> files, Boolean attachSessionLog, ToolExecutionContext context) {
		return I18NConstants.CREATE_ISSUE__TITLE.fill(title);
	}

	/**
	 * Prepares what {@link #createIssue} sends and shows it.
	 */
	public ApprovalPreview previewCreate(String title, String text, List<String> searchTexts,
			List<Integer> otherSubjects, List<AgentFile> files, Boolean attachSessionLog,
			ToolExecutionContext context) {
		return prepare(I18NConstants.CREATE_ISSUE, List.of(
			new ApprovalPreview.Field(I18NConstants.PREVIEW_TARGET, _service.get().target()),
			new ApprovalPreview.Field(I18NConstants.PREVIEW_TITLE, title.strip())),
			null, text, files, attachSessionLog, context);
	}

	/**
	 * Comments on an issue.
	 */
	@ToolMethod(
		description = {
			"Writes a comment on an existing issue of this application's issue tracker. The user is shown the complete "
				+ "comment and confirms it.",
			"Use it when the user's problem or wish is already reported and the user adds something to it." },
		mode = ToolMode.EXTERNAL,
		group = ToolGroups.FEEDBACK,
		marking = AnswerMarking.TOOL,
		confirmEveryCall = true,
		concurrencySafe = false,
		unavailable = "unavailable",
		check = "checkComment",
		commitMessage = "commentMessage",
		preview = "previewComment")
	public ToolResult commentIssue(
			@P("The number of the issue.") int number,
			@P(TEXT_DESCRIPTION) String text,
			@P(FILES_DESCRIPTION) List<AgentFile> files,
			@P(LOG_DESCRIPTION) Boolean attachSessionLog,
			ToolExecutionContext context) {
		Submission submission = takePrepared(context);
		String refusal = unavailable(context);
		if (refusal == null && submission == null) {
			refusal = NOT_SHOWN;
		}
		if (refusal != null) {
			return ToolResult.failure(refusal);
		}
		IssueTracker issues = _service.get().issues();
		try {
			issues.comment(number, submission.text());
		} catch (TopLogicException ex) {
			return ToolResult.failure("The issue tracker did not confirm the comment. Ask the user to look at the issue "
				+ "before you try again, it may have been written. " + failure(ex));
		}
		return ToolResult.of("The comment on issue " + number + " was written."
			+ LINK_FOR_THE_ANSWER + link(submission.commented())
			+ attach(issues, number, submission.files()) + DONE);
	}

	/**
	 * Refuses a call of {@link #commentIssue} nobody has to be asked about.
	 */
	public String checkComment(int number, String text, List<AgentFile> files, Boolean attachSessionLog,
			ToolExecutionContext context) {
		String refusal = checkSubmission(text, files, attachSessionLog, context);
		if (refusal != null) {
			return refusal;
		}
		try {
			IssueTracker issues = _service.get().issues();
			issues.get(number);
			return checkAttachments(issues, files, attachSessionLog);
		} catch (TopLogicException ex) {
			return failure(ex);
		}
	}

	/**
	 * The heading of the question whether to run {@link #commentIssue}.
	 */
	public ResKey commentMessage(int number, String text, List<AgentFile> files, Boolean attachSessionLog,
			ToolExecutionContext context) {
		return I18NConstants.COMMENT_ISSUE__NUMBER.fill(Integer.valueOf(number));
	}

	/**
	 * Prepares what {@link #commentIssue} sends and shows it.
	 */
	public ApprovalPreview previewComment(int number, String text, List<AgentFile> files, Boolean attachSessionLog,
			ToolExecutionContext context) {
		Issue issue = _service.get().issues().get(number);
		String state = Resources.getInstance().getString(
			issue.state() == IssueState.CLOSED ? I18NConstants.STATE_CLOSED : I18NConstants.STATE_OPEN);
		return prepare(I18NConstants.COMMENT_ISSUE, List.of(
			new ApprovalPreview.Field(I18NConstants.PREVIEW_TARGET, _service.get().target()),
			new ApprovalPreview.Field(I18NConstants.PREVIEW_ISSUE,
				issue.number() + ": " + issue.title() + " (" + state + ")\n" + issue.webUrl())),
			issue, text, files, attachSessionLog, context);
	}

	/** What holds for an issue as well as for a comment, without asking the issue tracker. */
	private String checkSubmission(String text, List<AgentFile> files, Boolean attachSessionLog,
			ToolExecutionContext context) {
		String problem = unavailable(context);
		if (problem != null) {
			return problem;
		}
		if (isBlank(text)) {
			return "Give the text.";
		}
		if (files == null || attachSessionLog == null) {
			// Not taken for "none": the user may have been told of a file that would be missing then.
			return "State which files are sent (files, an empty list for none) and whether the log of the chat is "
				+ "(attachSessionLog).";
		}
		if (!(context instanceof ToolContext toolContext) || reporter(toolContext) == null) {
			return "Only a user can report something, and this run acts for none.";
		}
		if (attachSessionLog.booleanValue()) {
			if (session(toolContext) == null) {
				return "This run belongs to no chat, so there is no log to attach.";
			}
			if (toolContext.transaction().isActive()) {
				return "The log of the chat cannot be attached in the same turn as a change of data. Call this tool "
					+ "again in a turn of its own.";
			}
		}
		if (files.size() > MAX_FILES) {
			return "At most " + MAX_FILES + " files can be attached.";
		}
		for (AgentFile file : files) {
			if (!isAttachable(file, toolContext)) {
				return "A given file does not belong to this chat or is no longer available. Only files the user "
					+ "attached to this chat can be sent.";
			}
		}
		return null;
	}

	private static String checkAttachments(IssueTracker issues, List<AgentFile> files, Boolean attachSessionLog) {
		if ((!files.isEmpty() || attachSessionLog.booleanValue()) && !issues.acceptsAttachments()) {
			return "This issue tracker accepts no attachments. Tell the user, and ask whether to send the text without "
				+ "them.";
		}
		return null;
	}

	private static boolean isAttachable(AgentFile file, ToolContext context) {
		ModelSecurity security = context.modelSecurity();
		AgentSession session = session(context);
		return file != null && session != null && security.canRead(file) && !file.isExpired()
			&& file.getFile() != null && session.getFiles().contains(file);
	}

	/** The refusal naming the issues that may be about the same subject, <code>null</code> for none. */
	private static String duplicates(IssueTracker issues, String title, List<String> searchTexts,
			List<Integer> otherSubjects) {
		Set<Integer> classified = otherSubjects == null ? Set.of() : new HashSet<>(otherSubjects);
		List<Issue> open = DuplicateSearch.find(issues, title, searchTexts).stream()
			.filter(issue -> !classified.contains(Integer.valueOf(issue.number())))
			.toList();
		if (open.isEmpty()) {
			return null;
		}
		return "No issue was filed: these issues may be about the same subject. Read them. If one is, name it to the "
			+ "user with state and link and offer a comment on it. Otherwise call again with their numbers in "
			+ "otherSubjects.\n"
			+ UntrustedEnvelope.ISSUES.wrap(issues.name(),
				open.stream().map(FeedbackTool::describe).collect(Collectors.joining("\n\n")));
	}

	private ApprovalPreview prepare(ResKey title, List<ApprovalPreview.Field> target, Issue commented,
			String text, List<AgentFile> files, Boolean attachSessionLog, ToolExecutionContext context) {
		ToolContext toolContext = (ToolContext) context;
		String complete = text + "\n\n"
			+ Resources.getInstance().getString(
				I18NConstants.REPORTED_BY__USER.fill(reporter(toolContext).getFullName()));

		Names names = new Names();
		List<Attachment> attachments = new ArrayList<>();
		List<ApprovalPreview.File> shown = new ArrayList<>();
		for (AgentFile file : files) {
			BinaryData copy = copy(file, names);
			attachments.add(new Attachment(copy.getName(), copy));
			shown.add(new ApprovalPreview.File(copy.getName(), copy.getSize(), copy.getContentType(),
				ReadFilter.idOf(file), null));
		}
		if (attachSessionLog.booleanValue()) {
			for (BinaryData log : sessionLog(toolContext)) {
				attachments.add(new Attachment(log.getName(), log));
				shown.add(new ApprovalPreview.File(log.getName(), log.getSize(), log.getContentType(), null,
					SessionLog.HTML_TYPE.equals(log.getContentType()) ? I18NConstants.LOG_NOTE_HTML
						: I18NConstants.LOG_NOTE_JSON));
			}
		}

		synchronized (_prepared) {
			_prepared.put(toolContext.executionHandle(),
				new Submission(toolContext.toolCallId(), complete, List.copyOf(attachments), commented));
		}
		List<ApprovalPreview.Field> fields = new ArrayList<>(target);
		fields.add(new ApprovalPreview.Field(I18NConstants.PREVIEW_TEXT, complete));
		return new ApprovalPreview(title, fields, shown, !_service.get().issues().isExternal());
	}

	/** What the user was shown for exactly this call. */
	private Submission takePrepared(ToolExecutionContext context) {
		if (!(context instanceof ToolContext toolContext)) {
			return null;
		}
		synchronized (_prepared) {
			Submission prepared = _prepared.remove(toolContext.executionHandle());
			return prepared != null && prepared.toolCallId() != null
				&& prepared.toolCallId().equals(toolContext.toolCallId()) ? prepared : null;
		}
	}

	/** A copy, so that what is sent stays what was shown, whatever happens to the file meanwhile. */
	private static BinaryData copy(AgentFile file, Names names) {
		BinaryDataSource source = file.getFile();
		BinaryData data = source.toData();
		String name = names.unique(AttachmentName.of(BinaryDataFactory.createBinaryData(new byte[0], null,
			file.getName())));
		try (InputStream in = data.getStream()) {
			return BinaryDataFactory.createFileBasedBinaryData(in, data.getContentType(), name);
		} catch (IOException ex) {
			throw new IllegalStateException("The file '" + name + "' cannot be read.", ex);
		}
	}

	private static List<BinaryData> sessionLog(ToolContext context) {
		// The turn that asks is recorded at its next step only. The question for the session returns
		// when the recording is done, because both run one after the other.
		context.executionHandle().checkpoint();
		AgentExecutionStore.getInstance().sessionOf(context.executionHandle().get());
		if (ThreadContextManager.getSubSession() != null) {
			HistoryUtils.updateSessionRevision();
		}
		AgentSession session = session(context);
		List<BinaryData> result = session == null ? List.of() : SessionLog.files(session, context.modelSecurity());
		if (result.isEmpty()) {
			throw new IllegalStateException("The user may not read the log of this chat, or nothing is recorded.");
		}
		return result;
	}

	/** The conversation the run belongs to, also for the run of a sub-agent; <code>null</code> for none. */
	private static AgentSession session(ToolContext context) {
		String id = context.runInfo().root().conversationId();
		if (isBlank(id)) {
			id = context.runInfo().conversationId();
		}
		AgentSession session = isBlank(id) ? null : AgentExecutionStore.getInstance().findSessionById(id);
		return session != null && context.modelSecurity().canRead(session) ? session : null;
	}

	private static Person reporter(ToolContext context) {
		RunPrincipal principal = context.security().principal();
		return principal == null ? null : principal.account();
	}

	/**
	 * Attaches the given files.
	 *
	 * <p>
	 * An answer without files says so: a run that forgot to pass a file would otherwise tell the user that
	 * it is attached.
	 * </p>
	 *
	 * @return What to add to the answer: which files are attached and which are missing. The issue
	 *         stays, whatever happens here.
	 */
	private static String attach(IssueTracker issues, int number, List<Attachment> files) {
		if (files.isEmpty()) {
			return "\nNo file is attached.";
		}
		List<String> attached = new ArrayList<>();
		List<String> missing = new ArrayList<>();
		List<String> uncertain = new ArrayList<>();
		for (Attachment file : files) {
			try {
				issues.attach(number, file.data());
				attached.add("'" + file.name() + "'");
			} catch (TopLogicException ex) {
				Logger.warn("File '" + file.name() + "' was not attached to issue " + number + " of " + issues.id()
					+ ".", ex, FeedbackTool.class);
				boolean refused = ex instanceof AttachmentException refusal
					&& refusal.getReason() != AttachmentException.Reason.NOT_CONFIRMED;
				(refused ? missing : uncertain).add("'" + file.name() + "': " + reason(ex));
			}
		}
		StringBuilder result = new StringBuilder();
		if (!attached.isEmpty()) {
			result.append("\nAttached: ").append(String.join(", ", attached)).append(".");
		}
		if (!missing.isEmpty()) {
			result.append("\nNOT attached, tell the user which files are missing and why, and do not file the issue or "
				+ "write the comment a second time:\n");
			result.append(UntrustedEnvelope.ISSUES.wrap(issues.name(), String.join("\n", missing)));
		}
		if (!uncertain.isEmpty()) {
			result.append("\nThe issue tracker did not confirm these files, they may be attached or not. Ask the user to "
				+ "look at the issue, and do not send them again unless the user says that they are missing:\n");
			result.append(UntrustedEnvelope.ISSUES.wrap(issues.name(), String.join("\n", uncertain)));
		}
		return result.toString();
	}

	/**
	 * The link to the given issue as the agent writes it into its answer.
	 *
	 * <p>
	 * Complete Markdown to copy: an agent that builds the link from an address alone loses a part of it,
	 * e.g. the slash an address within this application starts with.
	 * </p>
	 */
	private static String link(Issue issue) {
		String url = issue.webUrl().replace(" ", "%20").replace("(", "%28").replace(")", "%29");
		return "[Issue " + issue.number() + "](" + url + ")";
	}

	private static String describe(Issue issue) {
		StringBuilder result = new StringBuilder();
		result.append(issue.number()).append(": ").append(issue.title());
		result.append("\nState: ").append(issue.state().getExternalName());
		result.append("\nLink: ").append(link(issue));
		if (!isBlank(issue.body())) {
			String text = issue.body().strip();
			result.append("\nText: ")
				.append(text.length() <= MAX_EXCERPT ? text : text.substring(0, MAX_EXCERPT) + " [...]");
		}
		return result.toString();
	}

	/** The failure of the issue tracker for the model; the text can contain what the server answered. */
	private static String failure(TopLogicException ex) {
		return "The issue tracker reports:\n"
			+ UntrustedEnvelope.ISSUES.wrap("issue tracker", reason(ex));
	}

	private static String reason(TopLogicException ex) {
		return ToolDescriptions.englishPlainText(ex.getErrorKey());
	}

	private static boolean isBlank(String text) {
		return text == null || text.isBlank();
	}

	/** Gives each attachment of an issue a name of its own. */
	private static final class Names {

		private final Set<String> _used = new HashSet<>();

		String unique(String name) {
			String result = name;
			int dot = name.lastIndexOf('.');
			for (int n = 2; !_used.add(result); n++) {
				result = dot > 0 ? name.substring(0, dot) + "-" + n + name.substring(dot) : name + "-" + n;
			}
			return result;
		}

	}

}
