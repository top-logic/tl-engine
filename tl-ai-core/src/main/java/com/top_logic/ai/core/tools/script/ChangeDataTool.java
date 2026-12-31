/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.tools.script;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;

import com.top_logic.ai.tool.api.AnswerMarking;
import com.top_logic.ai.tool.api.P;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.ToolResult;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.DryRun.SkippedCall;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.basic.util.ResKey;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.I18NConstants;
import com.top_logic.ai.core.tools.model.ChangeAnswers;
import com.top_logic.ai.core.tools.model.ChangeRefused;
import com.top_logic.ai.core.tools.model.ChangeReport;
import com.top_logic.ai.core.tools.model.ModelReactions;
import com.top_logic.ai.core.tools.refusal.ApplicationRefusals;
import com.top_logic.ai.core.tools.script.TLScriptExecutor.Change;
import com.top_logic.util.TLContext;

/**
 * Changes data with one script in the application's query language (TL-Script), with the user's
 * rights: the tool for a set of objects chosen by a condition, values calculated from other data, or
 * several steps that belong together. One known object with given values is changed by the object
 * tools instead (#625).
 *
 * <h2>Only changes</h2>
 *
 * <p>
 * A script without any effect is refused, and pointed to {@code query} and {@code present}, which
 * read without anybody being asked. The refusal is given before anybody is asked to approve the call
 * ({@link ToolMethod#check()}), so a read never shows an approval prompt, and reading and changing
 * have one tool each (#630). The same check refuses a script that does not compile and, for a real
 * change, an account without {@link ToolGroups#DATA_WRITE} - each of them a prompt the user would
 * otherwise answer in vain.
 * </p>
 *
 * <h2>The dry run</h2>
 *
 * <p>
 * {@code dryRun=true} runs the change and answers what it would change - the same report a real run
 * answers with, values before and after - and saves nothing. It is a read
 * ({@link ToolMethod#dryRun()}): no approval, and no part in the turn's transaction. That holds by
 * construction rather than by care:
 * </p>
 * <ul>
 * <li>It runs in an interaction of its own for the same user, on a worker thread, in a transaction
 * that is always rolled back. The engine's transactions do not nest: rolling back one opened inside
 * the turn's transaction would fail the turn, and a separate interaction has a transaction context
 * of its own.</li>
 * <li>It runs in a {@link DryRun}: a function with an effect outside the database, which a rollback
 * does not take back, is not executed. The answer lists these calls. The script goes on with
 * <code>null</code> as their result.</li>
 * <li>It runs with the user's rights: the engine checks them inside the script, so a dry run refuses
 * what the real run would refuse.</li>
 * </ul>
 *
 * <h2>Rights</h2>
 *
 * <p>
 * The tool is in {@link ToolGroups#SCRIPT}; making a change costs {@link ToolGroups#DATA_WRITE} on top
 * (a dry run does not), decided by the run's own policy - background allowlist, administrator bypass,
 * role grants - exactly as for a {@code data.write} tool. A call in a system context is refused: the
 * engine checks no rights there and records no user as the author. What the answer shows passes
 * {@link ReadFilter}.
 * </p>
 */
public class ChangeDataTool implements AutoCloseable {

	/** What a refused change says it was trying to do. */
	private static final String OPERATION = "changing data with changeData";

	/** What the marked data of an answer is said to come from. */
	private static final String SOURCE = "changeData";

	/** How long an argument of a call that a dry run did not execute may be before it is cut. */
	private static final int MAX_ARGUMENT_LENGTH = ChangeReport.MAX_VALUE_LENGTH;

	/** What the transaction of a dry run is called. */
	private static final ResKey DRY_RUN = ResKey.text("changeData dry run");

	/** How many entries of a list the script returns are written out. */
	private static final int MAX_RESULT_ENTRIES = 10;

	/** What a dry run answers that is called after the tool was closed. */
	static final String STOPPING =
		"Not run: the application is stopping and starts no dry run. Nothing was changed.";

	/** How many seconds {@link #close()} waits for the dry runs that are still running. */
	static final long STOP_WAIT_SECONDS = 10;

	/** How long a dry run waits between two looks at whether the run was cancelled. */
	private static final long POLL_MS = 200;

	/**
	 * Where dry runs run: in an interaction of their own, which needs a thread of its own, in a
	 * sub-session derived from the one of the run they check for, since that run's interaction stays
	 * open while it waits. The threads end with {@link #close()}.
	 */
	private final ExecutorService _dryRuns = Executors.newCachedThreadPool(runnable -> {
		Thread thread = new Thread(runnable, "changeData-dry-run");
		thread.setDaemon(true);
		return thread;
	});

	/**
	 * Configuration for {@link ChangeDataTool}.
	 */
	public interface Config extends PolymorphicConfiguration<ChangeDataTool> {
		// no additional properties
	}

	/**
	 * Creates a new {@link ChangeDataTool}.
	 */
	public ChangeDataTool() {
		// Nothing to configure.
	}

	/**
	 * Creates a new {@link ChangeDataTool} from configuration.
	 */
	@SuppressWarnings("unused")
	@CalledByReflection
	public ChangeDataTool(InstantiationContext context, Config config) {
		// Nothing to configure.
	}

	/**
	 * Ends the threads of the dry runs. Called by the factory that created this tool when the tool
	 * registry shuts down.
	 *
	 * <p>
	 * A dry run that is still running is not interrupted, since an interrupt during a file read
	 * closes the database file of the whole application. The call waits up to
	 * {@value #STOP_WAIT_SECONDS} seconds for it; a later call of the tool is answered with a
	 * refusal.
	 * </p>
	 */
	@Override
	public void close() {
		_dryRuns.shutdown();
		try {
			if (!_dryRuns.awaitTermination(STOP_WAIT_SECONDS, TimeUnit.SECONDS)) {
				Logger.warn("A dry run of changeData is still running after " + STOP_WAIT_SECONDS
					+ " seconds; its thread ends with it.", ChangeDataTool.class);
			}
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	/**
	 * Runs a change, or with {@code dryRun} answers what it would change.
	 *
	 * @param script
	 *        The change, as one script.
	 * @param dryRun
	 *        Whether to run the change without saving it.
	 * @param context
	 *        The run: its rights and the turn's transaction.
	 * @return What was changed, or would be; a failed result for a script that is refused.
	 */
	@ToolMethod(description = "Change data with ONE script in the application's query language, with the"
		+ " user's rights: objects chosen by a condition, values calculated from other data, or several"
		+ " steps that belong together. E.g. raise the price of every open item by 10 %:"
		+ " ``all(`m:Item`).filter(i -> $i.get(`m:Item#status`) == `m:Status#OPEN`).foreach(i ->"
		+ " $i.set(`m:Item#price`, round(value: $i.get(`m:Item#price`) * 1.1, digits: 2)))``."
		+ " One known object with given values needs none: use updateObject, createObject or"
		+ " deleteObject. A script that only reads is refused: answer a question with query, show objects"
		+ " with present. Call it with dryRun=true first: the change runs without being saved, needs no"
		+ " approval, and the answer lists what it would change, with old and new values, and what the"
		+ " application's own rules change with it. A function that acts outside the database, e.g. sends"
		+ " a mail, is not executed in a dry run: it returns null, and the answer lists the call. Then call"
		+ " changeData again without dryRun: the user approves the change, and the answer lists what was"
		+ " changed - that is the confirmation. " + ApplicationRefusals.DESCRIPTION,
		mode = ToolMode.DATA_WRITE, group = ToolGroups.SCRIPT, marking = AnswerMarking.TOOL,
		dryRun = "dryRun", check = "refusal", commitMessage = "commitMessage")
	public ToolResult changeData(
			@P("The change as one script. Use the qualified names outlineModel or searchModel reported, and"
				+ " ``\"Type:123\".objectResolveKey()`` for an object by its id.") String script,
			@P(value = "true: run the change without saving it and answer what it would change. Needs no"
				+ " approval.", required = false) Boolean dryRun,
			ToolContext context) {
		boolean dry = Boolean.TRUE.equals(dryRun);
		Checked checked = check(script, dry, context);
		if (checked.refusal() != null) {
			return ToolResult.failure(checked.refusal());
		}
		if (dry) {
			return dryRun(checked.change(), context);
		}
		return ToolResult.of(change(checked.change(), context));
	}

	/**
	 * The commit message of {@link #changeData(String, Boolean, ToolContext)}: one for every call,
	 * because what a script changes is said by the script, not by its arguments.
	 */
	@CalledByReflection
	ResKey commitMessage(String script, Boolean dryRun, ToolContext context) {
		return I18NConstants.DATA_CHANGED_BY_SCRIPT;
	}

	/**
	 * Why a call of {@link #changeData(String, Boolean, ToolContext)} is refused, asked before
	 * anybody is asked to approve it.
	 *
	 * @return The refusal, or <code>null</code> if the call may proceed.
	 */
	String refusal(String script, Boolean dryRun, ToolContext context) {
		return check(script, Boolean.TRUE.equals(dryRun), context).refusal();
	}

	/**
	 * Everything that is decided before the script runs, in the order the model can act on it.
	 */
	private static Checked check(String script, boolean dry, ToolContext context) {
		String source = script == null ? "" : script.trim();
		if (source.isEmpty()) {
			return Checked.refused("No script. Pass the change as one, e.g."
				+ " ``\"Item:12\".objectResolveKey().set(`m:Item#price`, 450)``.");
		}
		if (ThreadContext.isSecurityBypassed() || TLContext.currentUser() == null) {
			return Checked.refused("This call runs without a user account, in a system context where the"
				+ " application checks no rights and records no author. Data is only changed in the name of the"
				+ " user the run acts for. Nothing was changed.");
		}
		Change change;
		try {
			change = TLScriptExecutor.compileChange(script);
		} catch (IllegalArgumentException ex) {
			return Checked.refused("The script does not compile, nothing was changed: " + ex.getMessage());
		}
		if (!change.changes()) {
			return Checked.refused("This script changes nothing - it only reads, and changeData is for changes."
				+ " To answer a question about the data, call query with the expression; to show objects to"
				+ " the user, call present with it where you have it. Neither needs an approval.");
		}
		if (!dry) {
			String denial = context.security().capabilityDenialReason(ToolGroups.DATA_WRITE, OPERATION);
			if (denial != null) {
				return Checked.refused(denial);
			}
		}
		return new Checked(null, change);
	}

	/**
	 * Runs the change in the turn's transaction, lets the model react to it, and answers what both
	 * changed.
	 *
	 * <p>
	 * A failure, and a change the rules of the application refuse, escapes as an exception: what the
	 * script wrote before cannot be taken back on its own, so the turn has to be rolled back as a
	 * whole, and the agent loop does that for a call that fails this way. The exception has no cause,
	 * because the messages of the causes are passed on, too.
	 * </p>
	 */
	private static String change(Change change, ToolContext context) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		ModelSecurity security = context.modelSecurity();
		ChangeReport.Baseline before = ChangeReport.baseline(kb);
		Answer answer;
		try {
			answer = TLScriptExecutor.executeChange(change.executor(), result -> {
				ModelReactions.run(kb);
				ChangeReport report = ChangeReport.since(before, kb, security);
				if (!report.violations().isEmpty()) {
					throw brokenRules(report);
				}
				return new Answer(report, result(result, ModelReactions.answerRights(security, kb)));
			});
		} catch (ChangeRefused ex) {
			throw ex;
		} catch (RuntimeException ex) {
			Logger.info("The script of changeData failed.", ex, ChangeDataTool.class);
			throw new IllegalStateException("The script failed: " + TLScriptExecutor.messageOf(ex) + "\n"
				+ ChangeAnswers.ROLLED_BACK);
		}
		ChangeReport report = answer.report();
		String outside = change.outsideKnowledgeBase() == null ? ""
			: "\nIt also called " + change.outsideKnowledgeBase()
				+ ", whose effect is outside the database and not listed here.";
		if (report.isEmpty()) {
			return "Done, but the script changed no data: no object matched its condition, or every object"
				+ " already had the new values." + outside + answer.result();
		}
		return "Done: the script " + report.summary() + ". " + ChangeAnswers.SAVED + outside
			+ "\n" + ReadFilter.marked(SOURCE, String.join("\n", report.lines()) + answer.result());
	}

	/**
	 * Runs the change where nothing of it can stay, and answers what it would change.
	 */
	private ToolResult dryRun(Change change, ToolContext context) {
		SubSessionContext session = ThreadContextManager.getSubSession();
		if (session == null) {
			return ToolResult.of("The dry run needs the session of the user the run acts for, and this call has"
				+ " none. Nothing was changed.");
		}
		ModelSecurity security = context.modelSecurity();
		Future<String> future;
		try {
			future = _dryRuns.submit(() -> ThreadContextManager.inDerivedContext(session, () -> {
				// The script is one of the run here, too: it asks for its subject and has its limits.
				try (RunSecurityBinding.Binding run = RunSecurityBinding.bind(context.security())) {
					return sandbox(change, security);
				}
			}));
		} catch (RejectedExecutionException ex) {
			// The tool was closed while the call was on its way.
			return ToolResult.failure(STOPPING);
		}
		// A cancelled dry run is given up, not interrupted: it works in the knowledge base, where an
		// interrupt during a file read closes H2's database file for the whole application. Its
		// transaction is rolled back whenever it ends.
		while (true) {
			if (context.cancellationToken().isCancelled()) {
				future.cancel(false);
				throw new CancellationException("The dry run was cancelled.");
			}
			try {
				return ToolResult.of(future.get(POLL_MS, TimeUnit.MILLISECONDS));
			} catch (TimeoutException ex) {
				// Still running - look at the cancellation again.
			} catch (InterruptedException ex) {
				future.cancel(false);
				Thread.currentThread().interrupt();
				throw new CancellationException("The dry run was interrupted.");
			} catch (ExecutionException ex) {
				Throwable cause = ex.getCause();
				if (cause instanceof RuntimeException failure) {
					throw failure;
				}
				throw new IllegalStateException("The dry run failed: " + cause.getMessage(), cause);
			}
		}
	}

	/**
	 * The dry run itself: the change in a transaction that is never committed, and in a
	 * {@link DryRun}.
	 *
	 * <p>
	 * The transaction is the first one of this interaction, so leaving the block rolls it back
	 * completely - the engine's rollback of an outermost transaction drops every modification of it.
	 * </p>
	 */
	private static String sandbox(Change change, ModelSecurity security) {
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		DryRun dryRun = new DryRun();
		try (ThreadLocalBinding<DryRun>.Handle binding = DryRun.bind(dryRun);
				Transaction tx = kb.beginTransaction(DRY_RUN)) {
			ModelReactions.conceal(kb);
			String answer = tried(change, kb, security, dryRun);
			// The calls name objects of the transaction, so they are described while it is open.
			return answer
				+ notExecuted(dryRun.getSkippedCalls(), ModelReactions.answerRights(security, kb));
		}
	}

	/**
	 * Runs the change and the reactions of the model to it, and answers what they would change.
	 */
	private static String tried(Change change, KnowledgeBase kb, ModelSecurity security, DryRun dryRun) {
		ChangeReport report;
		String returned;
		try {
			Object result = TLScriptExecutor.run(change.executor());
			ModelReactions.run(kb);
			report = ChangeReport.since(ChangeReport.Baseline.NONE, kb, security);
			if (!report.violations().isEmpty()) {
				throw brokenRules(report);
			}
			returned = result(result, ModelReactions.answerRights(security, kb));
		} catch (RuntimeException ex) {
			RuntimeException disclosed = ModelReactions.disclosed(ex, kb);
			if (disclosed instanceof ChangeRefused refused) {
				return "Dry run, nothing was saved: the application's rules would refuse the change.\n"
					+ refused.getRefusal() + "\nFix the script, then run the dry run again.";
			}
			return "Dry run, nothing was saved: the script failed - " + TLScriptExecutor.messageOf(disclosed)
				+ " Fix the script, then run the dry run again.";
		}
		if (report.isEmpty()) {
			return (dryRun.getSkippedCalls().isEmpty()
				? "Dry run, nothing was saved: run as it stands, the script would change nothing - no object"
					+ " matches its condition, or every object already has the new values."
				: "Dry run, nothing was saved: run as it stands, the script would change no data.") + returned;
		}
		return "Dry run, nothing was saved: the script " + report.summary() + ", and that was rolled back:\n"
			+ ReadFilter.marked(SOURCE, String.join("\n", report.lines()) + returned)
			+ "\nIf that is what the user asked for, call changeData again with the same script and"
			+ " without dryRun; the user is asked to approve it.";
	}

	/**
	 * The calls a dry run did not execute, as lines to append; empty if there are none.
	 *
	 * <p>
	 * Calls that read the same are listed once with their number.
	 * </p>
	 */
	private static String notExecuted(List<SkippedCall> calls, ModelSecurity security) {
		if (calls.isEmpty()) {
			return "";
		}
		ReadFilter filter = ReadFilter.forSecurity(security);
		Map<String, Integer> numbers = new LinkedHashMap<>();
		for (SkippedCall call : calls) {
			numbers.merge(described(call, filter), 1, Integer::sum);
		}
		List<String> lines = new ArrayList<>();
		numbers.forEach((call, number) -> lines.add("  " + call + (number == 1 ? "" : " - " + number + " times")));
		if (lines.size() > ChangeReport.MAX_LISTED) {
			int more = lines.size() - ChangeReport.MAX_LISTED;
			lines.subList(ChangeReport.MAX_LISTED, lines.size()).clear();
			lines.add("  ... and " + more + " more calls.");
		}
		return "\nNot executed, because this is a dry run:\n" + ReadFilter.marked(SOURCE, String.join("\n", lines));
	}

	/**
	 * One call, with its arguments as the principal may see them. For a call with values that were not
	 * computed with the rights of the principal, the arguments are unknown.
	 */
	private static String described(SkippedCall call, ReadFilter filter) {
		if (!call.hasArguments()) {
			return call.operation() + "(...)";
		}
		return call.arguments().stream()
			.map(argument -> shortened(ChangeReport.text(filter.disclose(argument))))
			.collect(Collectors.joining(", ", call.operation() + "(", ")"));
	}

	private static String shortened(String argument) {
		return argument.length() > MAX_ARGUMENT_LENGTH ? argument.substring(0, MAX_ARGUMENT_LENGTH) + "..."
			: argument;
	}

	/**
	 * What the script returned, as a line to append; empty for nothing worth saying - no value, an
	 * empty text, or the list of nothings {@code foreach} returns.
	 */
	private static String result(Object value, ModelSecurity security) {
		ReadFilter filter = ReadFilter.forSecurity(security);
		Object visible = filter.visible(value);
		if (visible instanceof Collection<?> many) {
			List<Object> values = many.stream().filter(Objects::nonNull).collect(Collectors.toList());
			if (values.isEmpty()) {
				return "";
			}
			if (values.size() > MAX_RESULT_ENTRIES) {
				return "\nThe script returns a list of " + values.size() + " entries.";
			}
			visible = values;
		}
		if (visible == null || "".equals(visible)) {
			return "";
		}
		return "\nThe script returns: " + ReadFilter.json(filter.disclose(visible));
	}

	/**
	 * What {@link #check(String, boolean, ToolContext)} decided.
	 *
	 * @param refusal
	 *        Why the call is refused, or <code>null</code>.
	 * @param change
	 *        The compiled change, for a call that is not refused.
	 */
	private record Checked(String refusal, Change change) {

		static Checked refused(String refusal) {
			return new Checked(refusal, null);
		}
	}

	/**
	 * The constraints the reported change violates, as the application's refusal of it.
	 */
	private static ChangeRefused brokenRules(ChangeReport report) {
		return new ChangeRefused(ApplicationRefusals.refusal()
			.setReasons(report.violations())
			.setMandatory(report.mandatory()));
	}

	/**
	 * What a change produced: the report and the script's own result.
	 */
	private record Answer(ChangeReport report, String result) {
		// Sole record.
	}

}
