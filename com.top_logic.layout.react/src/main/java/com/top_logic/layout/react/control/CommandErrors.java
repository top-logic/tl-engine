/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.base.services.simpleajax.HTMLFragment;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.exception.ErrorSeverity;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.util.DistinctMessages;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.basic.fragments.Fragments;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.Resources;
import com.top_logic.util.error.ErrorReporting;
import com.top_logic.util.error.TopLogicException;

/**
 * The single place where a failed command becomes a message the user can read.
 *
 * <p>
 * A command fails by throwing: a {@link TopLogicException} for a failure the user can act on, any
 * other {@link RuntimeException} for an internal problem. {@link #report(ErrorSink, Throwable, String, Class)}
 * writes the matching log entry and shows the exception in the window's snackbar,
 * {@link #show(ErrorSink, Throwable)} only shows it. Every server-side entry point that runs
 * application code on behalf of the client - the command dispatch, the upload endpoint, a value
 * listener of a field - reports its failures this way, so a failure looks the same to the user
 * wherever it happened.
 * </p>
 */
public final class CommandErrors {

	/**
	 * CSS classes of the summary line of a command-error message, separating it from the detail
	 * messages listed below it: the title of the alert the snackbar is (design system package).
	 */
	private static final String CSS_SNACKBAR_TITLE = "tl-alert__title tl-type-body-strong";

	private CommandErrors() {
		// Utility class.
	}

	/**
	 * The refusal of a command that is not executable in the given state.
	 *
	 * <p>
	 * The refusal has {@link ErrorSeverity#WARNING warning} severity, so that the user sees it as
	 * a hint rather than as a malfunction. Its title says that the command could not be executed,
	 * its {@link I18NRuntimeException#getDetails() details} give the state's reason, unless that
	 * is one of the generic reasons {@link ExecutableState#NOT_EXEC_HIDDEN_REASON} and
	 * {@link ExecutableState#NOT_EXEC_DISABLED_REASON} that would only repeat the title.
	 * </p>
	 *
	 * @param state
	 *        The state that keeps the command from executing.
	 * @return The exception to throw.
	 */
	public static TopLogicException notExecutable(ExecutableState state) {
		TopLogicException result =
			TopLogicException.warning(com.top_logic.layout.basic.I18NConstants.ERROR_COMMAND_NOT_EXECUTABLE);
		ResKey reason = state.getI18NReasonKey();
		boolean hasReason = reason != null && reason != ResKey.NONE
			&& reason != ExecutableState.NOT_EXEC_HIDDEN_REASON && reason != ExecutableState.NOT_EXEC_DISABLED_REASON;
		if (hasReason) {
			result.initDetails(reason);
		}
		return result;
	}

	/**
	 * A failure the user can act on, with a summary line and detail messages listed below it.
	 *
	 * <p>
	 * The details are chained as causes of the returned exception, which is where
	 * {@link #show(ErrorSink, Throwable)} finds them. The exception has
	 * {@link ErrorSeverity#ERROR error} severity: it reports a refusal, not a malfunction.
	 * </p>
	 *
	 * @param title
	 *        The summary of the failure.
	 * @param details
	 *        What the user has to know or change, one message each.
	 * @return The exception to throw.
	 */
	public static TopLogicException error(ResKey title, List<ResKey> details) {
		TopLogicException cause = detailChain(details);
		TopLogicException result = cause == null ? new TopLogicException(title) : new TopLogicException(title, cause);
		result.initSeverity(ErrorSeverity.ERROR);
		return result;
	}

	/**
	 * The refusal of a command because of input the user has to correct first, in fields inside
	 * the control the command was sent to.
	 *
	 * @see #invalidInput(ResKey, List, ReactControl)
	 */
	public static TopLogicException invalidInput(ResKey title, List<ResKey> details) {
		return invalidInput(title, details, null);
	}

	/**
	 * The refusal of a command because of input the user has to correct first, presented as
	 * {@link #error(ResKey, List)}.
	 *
	 * <p>
	 * After the refusal, the client moves the focus to the first field showing an error in the
	 * given scope, see {@link InvalidInputException}.
	 * </p>
	 *
	 * @param title
	 *        What the user has to do, e.g. fix the errors before saving.
	 * @param details
	 *        The errors, each naming where it is.
	 * @param scope
	 *        The control whose fields hold the input to correct, e.g. the form a save command
	 *        stores; {@code null} for the control the command was sent to.
	 * @return The exception to throw.
	 */
	public static TopLogicException invalidInput(ResKey title, List<ResKey> details, ReactControl scope) {
		TopLogicException cause = detailChain(details);
		TopLogicException result = cause == null ? new InvalidInputException(title, scope)
			: new InvalidInputException(title, cause, scope);
		result.initSeverity(ErrorSeverity.ERROR);
		return result;
	}

	/**
	 * The given failure as one caused by the given input: it is reported with the same messages, and
	 * the message is taken back as soon as the input is corrected.
	 *
	 * @param ex
	 *        What terminated the command.
	 * @param input
	 *        The input the command failed for.
	 * @return The exception to throw instead.
	 */
	public static CorrectableFailure correctable(RuntimeException ex, CorrectableInput input) {
		CorrectableFailure result;
		if (ex instanceof I18NFailure failure) {
			result = new CorrectableFailure(failure.getErrorKey(), ex, input);
			result.initSeverity(severity(ex));
			if (ex instanceof I18NRuntimeException runtime && runtime.getDetails() != null) {
				result.initDetails(runtime.getDetails());
			}
		} else {
			result = new CorrectableFailure(I18NConstants.ERROR_COMMAND_FAILED, ex, input);
			result.initSeverity(ErrorSeverity.SYSTEM_FAILURE);
			result.initDetails(ExceptionUtil.reasonKey(ex));
		}
		return result;
	}

	/**
	 * The given details as a chain of exceptions, the first detail outermost; {@code null} for no
	 * details.
	 */
	private static TopLogicException detailChain(List<ResKey> details) {
		TopLogicException cause = null;
		for (int n = details.size() - 1; n >= 0; n--) {
			cause = cause == null ? new TopLogicException(details.get(n)) : new TopLogicException(details.get(n), cause);
		}
		return cause;
	}

	/**
	 * The machine-readable code the answer to a command failing with the given exception carries,
	 * see {@link ReactCommandAnswer#failure(String, String, String)}.
	 *
	 * @return {@link ReactCommandAnswer#ERROR_CODE_INVALID_INPUT} for an
	 *         {@link InvalidInputException} in the cause chain, {@code null} otherwise.
	 */
	public static String errorCode(Throwable ex) {
		return invalidInputCause(ex) != null ? ReactCommandAnswer.ERROR_CODE_INVALID_INPUT : null;
	}

	/**
	 * The ID of the control whose fields hold the input a command failing with the given exception
	 * was refused for, see {@link InvalidInputException#getScope()}.
	 *
	 * @return {@code null} if there is no {@link InvalidInputException} in the cause chain, or if
	 *         it names no scope of its own.
	 */
	public static String invalidInputScope(Throwable ex) {
		InvalidInputException invalid = invalidInputCause(ex);
		return invalid != null ? invalid.getScope() : null;
	}

	private static InvalidInputException invalidInputCause(Throwable ex) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			if (current instanceof InvalidInputException invalid) {
				return invalid;
			}
		}
		return null;
	}

	/**
	 * The {@link ErrorSink} of the window the given command target lives in, <code>null</code> if the
	 * target {@link ReactCommandTarget#getReactContext() belongs to no window}.
	 */
	public static ErrorSink errorSink(ReactCommandTarget target) {
		ReactContext context = target == null ? null : target.getReactContext();
		return context == null ? null : context.getErrorSink();
	}

	/**
	 * Logs an exception thrown by application code and shows it in the given window.
	 *
	 * @param sink
	 *        Where to display the message, see {@link #show(ErrorSink, Throwable)}.
	 * @param ex
	 *        The exception that terminated the operation.
	 * @param description
	 *        Names the operation that failed, see {@link #log(Throwable, String, Class)}.
	 * @param caller
	 *        The class to log the entry for.
	 */
	public static void report(ErrorSink sink, Throwable ex, String description, Class<?> caller) {
		log(ex, description, caller);
		show(sink, ex);
	}

	/**
	 * Logs an exception thrown by application code and shows it in the given window below a summary
	 * of the caller, e.g. one naming the object the operation failed for.
	 *
	 * @param sink
	 *        Where to display the message, see {@link #show(ErrorSink, Throwable)}.
	 * @param title
	 *        The summary of the failure. What the exception gives as {@link #reason(Throwable)
	 *        reason} is listed below it, one line for each message.
	 * @param ex
	 *        The exception that terminated the operation.
	 * @param description
	 *        Names the operation that failed, see {@link #log(Throwable, String, Class)}.
	 * @param caller
	 *        The class to log the entry for.
	 */
	public static void report(ErrorSink sink, ResKey title, Throwable ex, String description, Class<?> caller) {
		log(ex, description, caller);
		show(sink, error(title, ex));
	}

	/**
	 * The failure with the given summary, whose details are what the given exception gives as
	 * {@link #reason(Throwable) reason}.
	 *
	 * @see #error(ResKey, List)
	 */
	public static TopLogicException error(ResKey title, Throwable ex) {
		return error(title, reasons(ex, Resources.getInstance()));
	}

	/**
	 * Writes the log entry for an exception thrown by application code.
	 *
	 * <p>
	 * Only {@linkplain ErrorReporting#isInternalError(Throwable) internal errors} are logged
	 * as errors; user-level failures (e.g. a rejected login) are logged at info level, since the
	 * window shows them to the user anyway. Such an entry has no stack trace, but contains all
	 * {@link #messages(Throwable) messages} of the failure in the
	 * {@link ResourcesModule#getLogLocale() language of the log}.
	 * </p>
	 *
	 * @param ex
	 *        The exception that terminated the operation.
	 * @param description
	 *        Names the operation that failed, e.g. the annotated handler and the control it was
	 *        invoked on. Used as prefix of the log message.
	 * @param caller
	 *        The class to log the entry for.
	 */
	public static void log(Throwable ex, String description, Class<?> caller) {
		if (ErrorReporting.isInternalError(ex)) {
			Logger.error(description + " failed.", ex, caller);
		} else {
			// A user-level problem (e.g. invalid input, denied login) that the UI reports to
			// the user anyway - not a malfunction worth an error log entry.
			Logger.info(description + " rejected: " + logText(ex), caller);
		}
	}

	/**
	 * The text of a log entry about the given exception that has no stack trace: everything the
	 * exception says about the failure, in the {@link ResourcesModule#getLogLocale() language of the
	 * log}.
	 *
	 * @param ex
	 *        The exception to describe.
	 * @return The {@link #messages(Throwable) messages} of the exception separated by blanks. For an
	 *         exception without a message for the user, its {@link ExceptionUtil#reasonKey(Throwable)
	 *         reason}.
	 */
	public static String logText(Throwable ex) {
		Resources resources = Resources.getLogInstance();
		return text(reasons(ex, resources), resources);
	}

	/**
	 * Shows an exception thrown by a command in the snackbar of the given {@link ErrorSink}.
	 *
	 * <p>
	 * The first {@link I18NFailure} of the cause chain gives the summary line, its
	 * {@link I18NRuntimeException#getDetails() details} and the messages of the {@link I18NFailure}s
	 * chained below it as causes (e.g. the individual constraint violations behind a vetoed commit)
	 * are listed below the summary, so the user learns which value on which object was rejected
	 * and where one message ends and the next begins. An exception without such a message is shown
	 * as a generic failure, with its {@link ExceptionUtil#reasonKey(Throwable) reason} as detail.
	 * </p>
	 *
	 * <p>
	 * The {@link I18NRuntimeException#getSeverity() severity} of the exception selects how the
	 * message is shown: {@link ErrorSeverity#INFO} as {@link ErrorSink#showInfo(HTMLFragment) info},
	 * {@link ErrorSeverity#WARNING} as {@link ErrorSink#showWarning(HTMLFragment) warning} (e.g. a
	 * command refused by its executability rule, see {@link #notExecutable(ExecutableState)}), and
	 * everything else as {@link ErrorSink#showError(HTMLFragment) error}.
	 * </p>
	 *
	 * <p>
	 * The error of a {@link CorrectableFailure} naming its {@link CorrectableFailure#getInput()
	 * input} is {@link ErrorSink#showRetractableError(HTMLFragment) taken back} as soon as the user
	 * has corrected the input.
	 * </p>
	 *
	 * @param sink
	 *        Where to display the message, <code>null</code> if the failing operation has no window
	 *        to report to. In that case, the failure is only logged.
	 * @param ex
	 *        The exception to report.
	 */
	public static void show(ErrorSink sink, Throwable ex) {
		List<ResKey> messages = messages(ex);
		display(sink, messages.get(0), messages.subList(1, messages.size()), severity(ex), correctableInput(ex));
	}

	/**
	 * The input the given failure is about, {@code null} if there is no {@link CorrectableFailure} in
	 * the cause chain naming one.
	 */
	private static CorrectableInput correctableInput(Throwable ex) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			if (current instanceof CorrectableFailure failure && failure.getInput() != null) {
				return failure.getInput();
			}
		}
		return null;
	}

	/**
	 * The messages the user reads about the given exception: the summary first, the details after
	 * it, each distinct message once. A message that is filled into one before it, such as the reason
	 * a summary names itself, is no detail of its own, see {@link DistinctMessages}.
	 *
	 * <p>
	 * The first {@link I18NFailure} of the cause chain gives the summary, its
	 * {@link I18NRuntimeException#getDetails() details} and the messages of the {@link I18NFailure}s
	 * chained below it the details. An exception without such a message is summarized as a
	 * generic failure, with its {@link ExceptionUtil#reasonKey(Throwable) reason} as detail.
	 * </p>
	 *
	 * @param ex
	 *        The exception to describe.
	 * @return The summary followed by the details, never empty.
	 *
	 * @see #show(ErrorSink, Throwable)
	 */
	public static List<ResKey> messages(Throwable ex) {
		return messages(ex, Resources.getInstance());
	}

	/**
	 * The {@link #messages(Throwable) messages} about the given exception, each distinct message in
	 * the language of the given {@link Resources} once.
	 */
	private static List<ResKey> messages(Throwable ex, Resources resources) {
		I18NFailure failure = ExceptionUtil.findI18NFailure(ex);
		ResKey titleKey = failure != null ? failure.getErrorKey() : I18NConstants.ERROR_COMMAND_FAILED;

		DistinctMessages distinct = new DistinctMessages(resources::getString);
		distinct.add(titleKey);
		List<ResKey> messages = new ArrayList<>();
		messages.add(titleKey);
		if (failure == null) {
			addDetail(messages, distinct, resources, ExceptionUtil.reasonKey(ex));
		} else {
			if (failure instanceof I18NRuntimeException runtime) {
				addDetail(messages, distinct, resources, runtime.getDetails());
			}
			for (Throwable cause = ((Throwable) failure).getCause(); cause != null; cause = cause.getCause()) {
				if (cause instanceof I18NFailure causeFailure) {
					addDetail(messages, distinct, resources, causeFailure.getErrorKey());
				}
			}
		}
		return messages;
	}

	/**
	 * What the given exception says about why an operation failed as one message, for a caller that
	 * can pass on only a single one.
	 *
	 * <p>
	 * These are the {@link #messages(Throwable) messages} of the exception, separated by blanks. An
	 * exception without a message for the user gives its {@link ExceptionUtil#reasonKey(Throwable)
	 * reason} alone: the generic summary would only repeat the one of the caller.
	 * </p>
	 *
	 * @param ex
	 *        The exception to describe.
	 * @return The joined messages, never <code>null</code>.
	 */
	public static ResKey reason(Throwable ex) {
		return reasons(ex, Resources.getInstance()).stream()
			.reduce(com.top_logic.basic.I18NConstants.JOIN__A_B::fill)
			.get();
	}

	/**
	 * The messages {@link #reason(Throwable)} consists of, never empty.
	 */
	private static List<ResKey> reasons(Throwable ex, Resources resources) {
		return ExceptionUtil.findI18NFailure(ex) != null ? messages(ex, resources)
			: List.of(ExceptionUtil.reasonKey(ex));
	}

	/**
	 * The {@link #messages(Throwable) messages} about the given exception as one text in the
	 * language of the current user, for a caller that reports a failure as plain text.
	 *
	 * <p>
	 * An exception without a message for the user - an internal error - is reported by the generic
	 * summary alone: its technical message is written in no particular language and names internals
	 * such as classes, so it stays in the {@link #log(Throwable, String, Class) log}.
	 * </p>
	 *
	 * @param ex
	 *        The exception to describe.
	 * @return The summary and the details, separated by blanks.
	 */
	public static String text(Throwable ex) {
		Resources resources = Resources.getInstance();
		if (ExceptionUtil.findI18NFailure(ex) == null) {
			return resources.getString(I18NConstants.ERROR_COMMAND_FAILED);
		}
		return text(messages(ex, resources), resources);
	}

	/**
	 * The given messages as one text, separated by blanks.
	 */
	private static String text(List<ResKey> messages, Resources resources) {
		StringBuilder result = new StringBuilder();
		for (ResKey message : messages) {
			if (result.length() > 0) {
				result.append(' ');
			}
			result.append(resources.getString(message));
		}
		return result.toString();
	}

	/**
	 * Displays the given message; an error about input the given control holds is taken back once
	 * the input is corrected.
	 */
	private static void display(ErrorSink sink, ResKey titleKey, List<ResKey> details, ErrorSeverity severity,
			CorrectableInput correctable) {
		if (sink == null) {
			Logger.warn("No ErrorSink available to show command error: " + titleKey, CommandErrors.class);
			return;
		}

		HTMLFragment title = Fragments.div(CSS_SNACKBAR_TITLE, Fragments.message(titleKey));

		HTMLFragment message = Fragments.concat(title, Fragments.messageList(details));
		switch (severity) {
			case INFO -> sink.showInfo(message);
			case WARNING -> sink.showWarning(message);
			case ERROR, SYSTEM_FAILURE -> {
				if (correctable != null) {
					correctable.whenCorrected(sink.showRetractableError(message));
				} else {
					sink.showError(message);
				}
			}
		}
	}

	/**
	 * The severity of the first {@link I18NRuntimeException} in the cause chain of the given
	 * exception, {@link ErrorSeverity#ERROR} for an exception without one.
	 */
	private static ErrorSeverity severity(Throwable ex) {
		for (Throwable current = ex; current != null; current = current.getCause()) {
			if (current instanceof I18NRuntimeException runtime) {
				return runtime.getSeverity();
			}
			if (current instanceof I18NFailure) {
				return ErrorSeverity.ERROR;
			}
		}
		return ErrorSeverity.ERROR;
	}

	/**
	 * Appends the given message unless it is empty or the messages before contain it.
	 */
	private static void addDetail(List<ResKey> details, DistinctMessages distinct, Resources resources,
			ResKey messageKey) {
		if (messageKey == null) {
			return;
		}
		String message = resources.getString(messageKey);
		if (message == null || message.isEmpty() || message.equals("null")) {
			return;
		}
		if (distinct.add(messageKey)) {
			details.add(messageKey);
		}
	}
}
