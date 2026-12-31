/*
 * SPDX-FileCopyrightText: 2011 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic;

import static com.top_logic.basic.shared.string.StringServicesShared.*;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

import javax.net.ssl.SSLException;

import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.util.DistinctMessages;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResKey1;
import com.top_logic.basic.util.ResKeyUtil;

/**
 * Methods and classes useful when working with {@link Throwable}s.
 * 
 * <p>
 * They are collected here even if they have their own class and file to easily find them.
 * It's not called <code>ThrowableUtil</code> as "Throwable" is a rarely used term.
 * It's called "exception handling" after all, not "throwable handling".
 * </p>
 * 
 * @author     <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class ExceptionUtil {

	/**
	 * Convenience variant of {@link Throwable#printStackTrace(PrintWriter)} that returns a string
	 * instead of writing to a {@link PrintWriter}.
	 */
	public static String printThrowableToString(Throwable throwable) {
		Writer writer = new StringWriter();
		throwable.printStackTrace(new PrintWriter(writer));
		return writer.toString();
	}

	/**
	 * @see MultiError#MultiError(String, List)
	 */
	public static MultiError createMultiError(String message, Throwable... throwables) {
		return new MultiError(message, throwables);
	}

	/**
	 * @see MultiError#MultiError(String, List)
	 */
	public static MultiError createMultiError(String message, List<? extends Throwable> throwables) {
		return new MultiError(message, throwables);
	}

	/**
	 * Creates a {@link RuntimeException} for the given message and {@link Throwable}s.
	 * <p>
	 * If the {@link List} is <code>null</code> or empty, a {@link RuntimeException} without cause
	 * is returned. <br/>
	 * If the {@link List} contains exactly one element, a {@link RuntimeException} with that single
	 * {@link Throwable} as cause is created. <br/>
	 * If the {@link List} contains multiple {@link Throwable}s, a {@link MultiError} is created.
	 * </p>
	 * 
	 * @param message
	 *        Must not be <code>null</code>.
	 * @param throwables
	 *        Must not contain <code>null</code>. Is allowed to be <code>null</code>.
	 */
	public static RuntimeException createException(String message, List<? extends Throwable> throwables) {
		if (throwables == null || throwables.isEmpty()) {
			return new RuntimeException(message);
		}
		if (throwables.size() == 1) {
			Throwable cause = throwables.get(0);
			return new RuntimeException(createErrorMessage(message, cause), cause);
		}
		return new MultiError(message, throwables);
	}

	/**
	 * Message for {@link #createException(String, List)}
	 */
	public static String createErrorMessage(String message, Throwable cause) {
		if (cause == null) {
			return message;
		}
		return message + " (" + cause.getClass().getName() +
			(cause.getMessage() == null ? "" : ": " + cause.getMessage()) + ")";
	}

	/**
	 * If the {@link Throwable} has a {@link Throwable#getCause() cause} with its own message,
	 * and that cause-message is not contained in the throwable message, it is appended to it.
	 * That "full message" makes analyzing errors easier,
	 * as you don't have to debug into a problem just to get the error message of the cause.
	 * 
	 * @param throwable Is allowed to be <code>null</code>.
	 * @return Never <code>null</code>
	 */
	public static String getFullMessage(Throwable throwable) {
		if (throwable == null) {
			return "null";
		}
		if (throwable.getCause() != null && !containsAllInfos(throwable, throwable.getCause())) {
			return getMessageWithClass(throwable) + " Caused by: " + getFullMessage(throwable.getCause());
		}
		return getMessageWithClass(throwable);
	}

	/**
	 * Does the message of the {@link Throwable} contain all the information in the given cause?
	 * <p>
	 * "All information" means: The {@link Throwable#getMessage() message} and the
	 * {@link Class#getSimpleName() (simple) class name}.
	 * </p>
	 */
	private static boolean containsAllInfos(Throwable throwable, Throwable cause) {
		if (cause == null) {
			return true;
		}
		return messageContainsCauseMessage(throwable, cause)
			&& messageContainsCauseClass(throwable, cause);
	}

	private static boolean messageContainsCauseMessage(Throwable throwable, Throwable cause) {
		return nonNull(throwable.getMessage()).contains(nonNull(cause.getMessage()));
	}

	private static boolean messageContainsCauseClass(Throwable throwable, Throwable cause) {
		return nonNull(throwable.getMessage()).contains(cause.getClass().getSimpleName());
	}

	private static String getMessageWithClass(Throwable throwable) {
		if (throwable == null) {
			return "null";
		}
		if (messageContainsClass(throwable)) {
			return throwable.getMessage();
		}
		return throwable.getClass().getName() + ": " + nonNull(throwable.getMessage());
	}

	private static boolean messageContainsClass(Throwable throwable) {
		if (throwable == null) {
			return false;
		}
		return getMessage(throwable).contains(throwable.getClass().getSimpleName());
	}

	/**
	 * Returns the {@link Throwable#getMessage() message} of the {@link Throwable} nullsafe: If
	 * the throwable or its message is <code>null</code>, the empty string is returned.
	 * 
	 * @return Never <code>null</code>
	 */
	public static String getMessage(Throwable throwable) {
		return throwable == null ? "" : nonNull(throwable.getMessage());
	}

	/**
	 * Creates a List from the cause chain.
	 * <p>
	 * Starts with the given {@link Throwable}.
	 * </p>
	 * <p>
	 * If a {@link Throwable} has itself as cause (which should not happen), the chain is ending
	 * with that {@link Throwable}.
	 * </p>
	 * 
	 * @param throwable
	 *        Is allowed to be null, resulting in an empty list.
	 * @return Never null. Never contains null. Always mutable. Always expand-/shrink-able.
	 */
	public static List<Throwable> getCauseChain(Throwable throwable) {
		List<Throwable> result = new ArrayList<>();
		Throwable cause = throwable;
		while (cause != null) {
			result.add(cause);
			if (cause == cause.getCause()) {
				// Prevent infinite loop
				break;
			}
			cause = cause.getCause();
		}
		return result;
	}

	/**
	 * The first (outermost) {@link I18NFailure} in the {@link #getCauseChain(Throwable) cause
	 * chain} of the given exception.
	 *
	 * @param ex
	 *        The exception to start the search at, may be <code>null</code>.
	 * @return The outermost {@link I18NFailure}, or <code>null</code> if the chain holds none.
	 */
	public static I18NFailure findI18NFailure(Throwable ex) {
		for (Throwable cause : getCauseChain(ex)) {
			if (cause instanceof I18NFailure failure) {
				return failure;
			}
		}
		return null;
	}

	/**
	 * The reason of a failure that a user reads.
	 *
	 * <p>
	 * The reason is
	 * </p>
	 * <ol>
	 * <li>the {@link I18NFailure#getErrorKey() message} of the outermost {@link I18NFailure} of the
	 * {@link #getCauseChain(Throwable) cause chain},</li>
	 * <li>otherwise, if a connection over the network failed, a description of that failure: an
	 * unknown host, a refused connection, no answer in time, or no secure connection. The
	 * exceptions of the network often have no message, or one that says little to a user, e.g. only
	 * the name of the unknown host. What their message tells beyond the description is part of
	 * it,</li>
	 * <li>otherwise the message of the innermost exception in the chain with a non-blank message
	 * (a wrapper often only repeats the context of the failure). A message equal to the
	 * {@link Throwable#toString() description} of the exception's cause does not count: it is the
	 * message a wrapper such as <code>new RuntimeException(cause)</code> gets from its cause and
	 * names the class of the cause,</li>
	 * <li>otherwise the simple class name of the innermost exception.</li>
	 * </ol>
	 *
	 * @param ex
	 *        The failure to describe, must not be <code>null</code>.
	 * @return The reason, never <code>null</code>.
	 *
	 * @see #reason(Throwable)
	 * @see #reasonsKey(Throwable)
	 */
	public static ResKey reasonKey(Throwable ex) {
		I18NFailure failure = findI18NFailure(ex);
		if (failure != null) {
			return failure.getErrorKey();
		}
		List<Throwable> chain = getCauseChain(ex);
		ResKey networkReason = networkReason(chain);
		if (networkReason != null) {
			return networkReason;
		}
		for (int n = chain.size() - 1; n >= 0; n--) {
			Throwable current = chain.get(n);
			String message = current.getMessage();
			if (message != null && !message.isBlank() && !isCauseDescription(current, message)) {
				return ResKey.text(message);
			}
		}
		return ResKey.text(chain.get(chain.size() - 1).getClass().getSimpleName());
	}

	/**
	 * The description of the network failure in the given cause chain.
	 *
	 * <p>
	 * An unknown host is searched first, since the HTTP client of Java reports it as
	 * {@link ConnectException} caused by an {@link UnresolvedAddressException}. Otherwise the
	 * outermost exception decides: a timeout while connecting is a {@link HttpTimeoutException}
	 * caused by a {@link ConnectException}.
	 * </p>
	 *
	 * @return <code>null</code> if no exception of the chain is a known failure of the network.
	 */
	private static ResKey networkReason(List<Throwable> chain) {
		for (Throwable cause : chain) {
			if (cause instanceof UnknownHostException) {
				return withDetail(cause, I18NConstants.REASON_UNKNOWN_HOST,
					I18NConstants.REASON_UNKNOWN_HOST__DETAIL);
			}
			if (cause instanceof UnresolvedAddressException) {
				return I18NConstants.REASON_UNKNOWN_HOST;
			}
		}
		for (Throwable cause : chain) {
			if (cause instanceof HttpTimeoutException || cause instanceof SocketTimeoutException) {
				return I18NConstants.REASON_TIMEOUT;
			}
			if (cause instanceof ConnectException || cause instanceof NoRouteToHostException) {
				return withDetail(cause, I18NConstants.REASON_NO_CONNECTION,
					I18NConstants.REASON_NO_CONNECTION__DETAIL);
			}
			if (cause instanceof SSLException) {
				return withDetail(cause, I18NConstants.REASON_NO_SECURE_CONNECTION,
					I18NConstants.REASON_NO_SECURE_CONNECTION__DETAIL);
			}
		}
		return null;
	}

	private static ResKey withDetail(Throwable ex, ResKey plain, ResKey1 detailed) {
		String message = ex.getMessage();
		return message == null || message.isBlank() || isCauseDescription(ex, message) ? plain
			: detailed.fill(message);
	}

	/**
	 * Whether the given message is the {@link Throwable#toString() description} of the cause of
	 * the given exception, the message {@link Throwable#Throwable(Throwable)} derives from it.
	 */
	private static boolean isCauseDescription(Throwable ex, String message) {
		Throwable cause = ex.getCause();
		return cause != null && cause != ex && message.equals(cause.toString());
	}

	/**
	 * The {@link #reasonKey(Throwable) reason} of a failure as text in the
	 * {@link ThreadContext#getLocale() locale of the current thread}.
	 *
	 * @param ex
	 *        The failure to describe, must not be <code>null</code>.
	 * @return The reason, never <code>null</code>.
	 */
	public static String reason(Throwable ex) {
		return ResKeyUtil.getTranslation(reasonKey(ex), ThreadContext.getLocale());
	}

	/**
	 * All reasons of a failure that a user reads, as one message.
	 *
	 * <p>
	 * The {@link I18NFailure#getErrorKey() messages} of all {@link I18NFailure}s of the
	 * {@link #getCauseChain(Throwable) cause chain}, outermost first, each text (in the
	 * {@link ThreadContext#getLocale() locale of the current thread}) once, joined by
	 * {@link I18NConstants#JOIN__A_B}. A message that is filled into one before it is left out, see
	 * {@link DistinctMessages}. A chain without {@link I18NFailure} gives its
	 * {@link #reasonKey(Throwable) reason}.
	 * </p>
	 *
	 * @param ex
	 *        The failure to describe, must not be <code>null</code>.
	 * @return The joined reasons, never <code>null</code>.
	 */
	public static ResKey reasonsKey(Throwable ex) {
		Locale locale = ThreadContext.getLocale();
		DistinctMessages messages = new DistinctMessages(key -> ResKeyUtil.getTranslation(key, locale));
		ResKey result = null;
		for (Throwable cause : getCauseChain(ex)) {
			if (cause instanceof I18NFailure failure) {
				ResKey message = failure.getErrorKey();
				if (messages.add(message)) {
					result = result == null ? message : I18NConstants.JOIN__A_B.fill(result, message);
				}
			}
		}
		return result != null ? result : reasonKey(ex);
	}

	/**
	 * Re-throws the given {@link Throwable} wrapped into a {@link RuntimeException} with the given
	 * message and the message of the cause.
	 * 
	 * @param message
	 *        Is not allowed to be null.
	 * @param cause
	 *        Is not allowed to be null.
	 * @return Never returns.
	 * @throws RuntimeException
	 *         Always.
	 */
	public static RuntimeException rethrow(String message, Throwable cause) {
		checkRethrowArguments(message, cause);
		throw new RuntimeException(message + " Cause: " + cause.getMessage(), cause);
	}

	private static void checkRethrowArguments(String message, Throwable cause) {
		if ((cause == null) && (message == null)) {
			throw new RuntimeException("META ERROR: Missing message and cause when calling 'rethrow'.");
		}
		if (cause == null) {
			throw new RuntimeException("META ERROR: Missing cause when calling 'rethrow'."
				+ " Original problem: " + message);
		}
		if (message == null) {
			throw new RuntimeException("META ERROR: Missing message when calling 'rethrow'."
				+ " Original problem" + cause.getMessage(), cause);
		}
	}

	/**
	 * Runs the given {@link Supplier}.
	 * <p>
	 * When a {@link Throwable} is thrown, the {@link Throwable} is logged and the given
	 * {@link Function} is called with the {@link Throwable}. The {@link Function} has to compute
	 * the error result, which is then returned. When the Function throws something, too, it is not
	 * caught.
	 * </p>
	 * 
	 * @param unsafeCode
	 *        Is not allowed to be null.
	 * @param errorResult
	 *        Is not allowed to be null.
	 * @param caller
	 *        The class for which the error is logged.
	 */
	public static <T> T runAndLogErrors(Supplier<? extends T> unsafeCode,
			Function<? super Throwable, ? extends T> errorResult, Class<?> caller) {
		try {
			return unsafeCode.get();
		} catch (RuntimeException | Error exception) {
			logError(exception.getMessage(), exception, caller);
			return errorResult.apply(exception);
		}
	}

	/**
	 * Runs the given {@link Supplier}.
	 * <p>
	 * When a {@link Throwable} is thrown, the {@link Throwable} is logged and the given
	 * {@link Function} is called with the {@link Throwable}. The {@link Function} has to compute
	 * the error result, which is then returned. When the {@link Function} throws something, too, it
	 * is not caught.
	 * </p>
	 * 
	 * @param unsafeCode
	 *        Is not allowed to be null.
	 * @param caller
	 *        The class for which the error is logged.
	 */
	public static void runAndLogErrors(Runnable unsafeCode, Class<?> caller) {
		try {
			unsafeCode.run();
		} catch (RuntimeException | Error exception) {
			logError(exception.getMessage(), exception, caller);
		}
	}

	private static void logError(String message, Throwable exception, Class<?> caller) {
		Logger.error(message, exception, caller);
	}

	/**
	 * Creates an {@link Exception} to be thrown when a "switch-block" over an enum has not covered
	 * all cases.
	 * 
	 * <p>
	 * The IDE can be configured that the compiler creates an error when there is no switch case for
	 * some enum constant. Nethertheless, is it necessary to write code for such case. Usage:
	 * 
	 * <pre>
	 * enum MyEnum { A, B, C;}
	 * ...
	 * long foo(MyEnum value) {
	 *   switch(value) {
	 *    case A: return -1;
	 *    case B: return -3;
	 *    case C: return 47;
	 *   }
	 *   throw ExceptionUtil.uncoveredEnum(value);
	 * }
	 * </pre>
	 * </p>
	 * 
	 * @param uncovered
	 *        Enum constant for which no switch state exists.
	 * @return {@link UnreachableAssertion}, that states that the given constant is not covered.
	 */
	public static UnreachableAssertion uncoveredEnum(Enum<?> uncovered) {
		return new UnreachableAssertion("Uncovered " + uncovered.getClass().getName() + ": " + uncovered.name());
	}

}
