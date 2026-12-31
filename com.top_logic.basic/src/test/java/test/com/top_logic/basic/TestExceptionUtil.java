/*
 * SPDX-FileCopyrightText: 2012 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.basic;

import static com.top_logic.basic.ExceptionUtil.*;

import java.io.EOFException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.channels.UnresolvedAddressException;
import java.util.Arrays;
import java.util.Locale;
import java.util.NoSuchElementException;

import javax.net.ssl.SSLHandshakeException;

import jakarta.servlet.ServletException;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.I18NConstants;
import com.top_logic.basic.MultiError;
import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;

/**
 * Tests for: {@link ExceptionUtil}
 * 
 * @author     <a href="mailto:jst@top-logic.com">Jan Stolzenburg</a>
 */
public class TestExceptionUtil extends TestCase {

	public void testPrintThrowableToString() {
		String message1 = "Outer Exception";
		String message2 = "Inner Exception";
		String message3 = "Innermost";
		Throwable exception3 = new NoSuchElementException(message3);
		Throwable exception2 = new IllegalStateException(message2, exception3);
		Throwable exception1 = new RuntimeException(message1, exception2);
		String printedException = printThrowableToString(exception1);
		
		// It would be to complicated to check for the exact content.
		// Therefore, we check only multiple "hints" if it works.
		assertContains(printedException, message1);
		assertContains(printedException, message2);
		assertContains(printedException, message3);
		assertContains(printedException, exception1.getClass().getCanonicalName());
		assertContains(printedException, exception2.getClass().getCanonicalName());
		assertContains(printedException, exception3.getClass().getCanonicalName());
		assertContains(printedException, this.getClass().getCanonicalName()); // Appears within
																				// Stacktrace
	}

	public void testCreateMultiErrorWithArray() {
		MultiError multiError = createMultiError("Outer Message", new RuntimeException(), new IllegalStateException());
		assertNotNull(multiError);
		assertContains(multiError.getMessage(), "Outer Message");
		assertTrue(multiError.getErrors().get(0) instanceof RuntimeException);
		assertTrue(multiError.getErrors().get(1) instanceof IllegalStateException);
	}

	public void testCreateMultiErrorWithList() {
		MultiError multiError = createMultiError("Outer Message", Arrays.<Throwable>asList(new RuntimeException(), new IllegalStateException()));
		assertNotNull(multiError);
		assertContains(multiError.getMessage(), "Outer Message");
		assertTrue(multiError.getErrors().get(0) instanceof RuntimeException);
		assertTrue(multiError.getErrors().get(1) instanceof IllegalStateException);
	}
	
	public void testGetMessage() {
		assertEquals("", getMessage(null));
		assertEquals("", getMessage(new RuntimeException((String) null)));
		assertEquals("Test Message", getMessage(new RuntimeException("Test Message")));
	}

	public void testGetFullMessage() {
		assertEquals("null", getFullMessage(null));
		
		assertEquals("java.lang.RuntimeException: ", getFullMessage(new RuntimeException()));
		assertEquals("java.lang.RuntimeException: ", getFullMessage(new RuntimeException((String) null)));
		assertEquals("java.lang.RuntimeException: ", getFullMessage(new RuntimeException("")));
		assertEquals("java.lang.RuntimeException: Outer Message", getFullMessage(new RuntimeException("Outer Message")));
		
		assertEquals("java.lang.RuntimeException: ", getFullMessage(new RuntimeException((Throwable) null)));
		assertEquals("java.lang.RuntimeException: ", getFullMessage(new RuntimeException((String) null, null)));
		assertEquals("java.lang.RuntimeException: ", getFullMessage(new RuntimeException("", null)));
		assertEquals("java.lang.RuntimeException: Outer Message", getFullMessage(new RuntimeException("Outer Message", null)));
		
		assertEquals("java.lang.RuntimeException: java.lang.IllegalStateException", getFullMessage(new RuntimeException(new IllegalStateException())));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException((String) null, new IllegalStateException())));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException("", new IllegalStateException())));
		assertEquals("java.lang.RuntimeException: Outer Message Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException("Outer Message", new IllegalStateException())));
		
		assertEquals("java.lang.RuntimeException: java.lang.IllegalStateException", getFullMessage(new RuntimeException(new IllegalStateException((String) null))));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException((String) null, new IllegalStateException((String) null))));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException("", new IllegalStateException((String) null))));
		assertEquals("java.lang.RuntimeException: Outer Message Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException("Outer Message", new IllegalStateException((String) null))));
		
		assertEquals("java.lang.RuntimeException: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException(new IllegalStateException(""))));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException((String) null, new IllegalStateException(""))));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException("", new IllegalStateException(""))));
		assertEquals("java.lang.RuntimeException: Outer Message Caused by: java.lang.IllegalStateException: ", getFullMessage(new RuntimeException("Outer Message", new IllegalStateException(""))));
		
		assertEquals("java.lang.RuntimeException: java.lang.IllegalStateException: Inner Message", getFullMessage(new RuntimeException(new IllegalStateException("Inner Message"))));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: Inner Message", getFullMessage(new RuntimeException((String) null, new IllegalStateException("Inner Message"))));
		assertEquals("java.lang.RuntimeException:  Caused by: java.lang.IllegalStateException: Inner Message", getFullMessage(new RuntimeException("", new IllegalStateException("Inner Message"))));
		assertEquals("java.lang.RuntimeException: Outer Message Caused by: java.lang.IllegalStateException: Inner Message", getFullMessage(new RuntimeException("Outer Message", new IllegalStateException("Inner Message"))));
		
	}
	
	public void testGetFullMessageWithServletException() {
		
		assertEquals("jakarta.servlet.ServletException: ", getFullMessage(new ServletException()));
		assertEquals("jakarta.servlet.ServletException: ", getFullMessage(new ServletException((String)null)));
		assertEquals("jakarta.servlet.ServletException: ", getFullMessage(new ServletException("")));
		assertEquals("jakarta.servlet.ServletException: Outer Message", getFullMessage(new ServletException("Outer Message")));
		
		// Throws an NPE within ServletException itself:
		// assertEquals("jakarta.servlet.ServletException", getFullMessage(new ServletException((Throwable)null)));
		assertEquals("jakarta.servlet.ServletException: ", getFullMessage(new ServletException((String)null, null)));
		assertEquals("jakarta.servlet.ServletException: ", getFullMessage(new ServletException("", null)));
		assertEquals("jakarta.servlet.ServletException: Outer Message", getFullMessage(new ServletException("Outer Message", null)));
		
		assertEquals("jakarta.servlet.ServletException: java.lang.IllegalStateException", getFullMessage(new ServletException(new IllegalStateException())));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException((String)null, new IllegalStateException())));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException("", new IllegalStateException())));
		assertEquals("jakarta.servlet.ServletException: Outer Message Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException("Outer Message", new IllegalStateException())));
		
		assertEquals("jakarta.servlet.ServletException: java.lang.IllegalStateException", getFullMessage(new ServletException(new IllegalStateException((String)null))));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException((String)null, new IllegalStateException((String)null))));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException("", new IllegalStateException((String)null))));
		assertEquals("jakarta.servlet.ServletException: Outer Message Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException("Outer Message", new IllegalStateException((String)null))));
		
		assertEquals("jakarta.servlet.ServletException: java.lang.IllegalStateException: ", getFullMessage(new ServletException(new IllegalStateException(""))));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException((String)null, new IllegalStateException(""))));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException("", new IllegalStateException(""))));
		assertEquals("jakarta.servlet.ServletException: Outer Message Caused by: java.lang.IllegalStateException: ", getFullMessage(new ServletException("Outer Message", new IllegalStateException(""))));
		
		assertEquals("jakarta.servlet.ServletException: java.lang.IllegalStateException: Inner Message", getFullMessage(new ServletException(new IllegalStateException("Inner Message"))));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: Inner Message", getFullMessage(new ServletException((String)null, new IllegalStateException("Inner Message"))));
		assertEquals("jakarta.servlet.ServletException:  Caused by: java.lang.IllegalStateException: Inner Message", getFullMessage(new ServletException("", new IllegalStateException("Inner Message"))));
		assertEquals("jakarta.servlet.ServletException: Outer Message Caused by: java.lang.IllegalStateException: Inner Message", getFullMessage(new ServletException("Outer Message", new IllegalStateException("Inner Message"))));
		
	}
	
	public void testFindI18NFailure() {
		I18NRuntimeException outer = new I18NRuntimeException(I18NConstants.ERROR_RELOAD_REFUSED,
			new CheckedI18NException(I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill("inner")));
		Throwable ex = new RuntimeException(new IllegalStateException("wrapper", outer));

		assertSame(outer, findI18NFailure(ex));
		assertNull(findI18NFailure(new RuntimeException("no i18n", new IOException("io"))));
		assertNull(findI18NFailure(null));
	}

	public void testReasonKeyI18NFailureDeepInChain() {
		ResKey key = I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill("deep");
		Throwable ex = new RuntimeException("Outer technical message",
			new IllegalStateException(new I18NRuntimeException(key, new IOException("Connection refused"))));

		assertEquals(key, reasonKey(ex));
	}

	public void testReasonKeyOutermostI18NFailure() {
		ResKey outerKey = I18NConstants.ERROR_RELOAD_REFUSED;
		ResKey innerKey = I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill("inner");
		Throwable ex = new RuntimeException(
			new I18NRuntimeException(outerKey, new RuntimeException(new CheckedI18NException(innerKey))));

		assertEquals(outerKey, reasonKey(ex));
	}

	public void testReasonKeyInnermostMessage() {
		Throwable ex = new RuntimeException(new IOException("Connection refused"));

		// The wrapper's message is "java.io.IOException: Connection refused".
		assertEquals(ResKey.text("Connection refused"), reasonKey(ex));
		assertEquals(ResKey.text("Connection refused"),
			reasonKey(new RuntimeException("Reading config failed", new IOException("Connection refused"))));
	}

	public void testReasonKeySkipsBlankMessages() {
		assertEquals(ResKey.text("Outer"),
			reasonKey(new RuntimeException("Outer", new IOException("", new IllegalStateException("  ")))));
		assertEquals(ResKey.text("Outer"),
			reasonKey(new RuntimeException("Outer", new IOException((String) null))));
	}

	public void testReasonKeyClassNameOfInnermost() {
		assertEquals(ResKey.text("EOFException"), reasonKey(new EOFException()));
		assertEquals(ResKey.text("EOFException"),
			reasonKey(new RuntimeException("", new IOException("  ", new EOFException()))));
	}

	public void testReasonKeyIgnoresDerivedWrapperMessage() {
		// The wrapper's message is "java.io.EOFException", derived from its cause.
		assertEquals(ResKey.text("EOFException"), reasonKey(new RuntimeException(new EOFException())));
		assertEquals(ResKey.text("EOFException"),
			reasonKey(new IllegalStateException(new RuntimeException(new EOFException()))));

		// The wrapper's message is "java.io.IOException: Connection refused".
		assertEquals(ResKey.text("Connection refused"),
			reasonKey(new IllegalStateException(new RuntimeException(new IOException("Connection refused")))));
	}

	public void testReasonKeyWrapperOwnMessageOverMessagelessCause() {
		assertEquals(ResKey.text("Connecting to the server failed"),
			reasonKey(new RuntimeException("Connecting to the server failed", new EOFException())));
		assertEquals(ResKey.text("Connecting to the server failed"),
			reasonKey(new RuntimeException("Connecting to the server failed",
				new RuntimeException(new EOFException()))));
	}

	public void testReasonKeyNetworkFailure() {
		assertEquals(I18NConstants.REASON_UNKNOWN_HOST__DETAIL.fill("host.test"),
			reasonKey(new RuntimeException(new UnknownHostException("host.test"))));
		assertEquals(I18NConstants.REASON_UNKNOWN_HOST, reasonKey(new UnknownHostException()));
		assertEquals(I18NConstants.REASON_NO_CONNECTION, reasonKey(new ConnectException()));
		assertEquals(I18NConstants.REASON_NO_CONNECTION__DETAIL.fill("Connection refused"),
			reasonKey(new ConnectException("Connection refused")));
		assertEquals(I18NConstants.REASON_NO_CONNECTION__DETAIL.fill("No route to host"),
			reasonKey(new NoRouteToHostException("No route to host")));
		assertEquals(I18NConstants.REASON_TIMEOUT, reasonKey(new HttpTimeoutException("request timed out")));
		assertEquals(I18NConstants.REASON_TIMEOUT, reasonKey(new SocketTimeoutException("Read timed out")));
		assertEquals(I18NConstants.REASON_NO_SECURE_CONNECTION, reasonKey(new SSLHandshakeException(null)));
		assertEquals(I18NConstants.REASON_NO_SECURE_CONNECTION__DETAIL.fill("not trusted"),
			reasonKey(new SSLHandshakeException("not trusted")));
	}

	/** The exceptions as the HTTP client of Java nests them. */
	public void testReasonKeyNestedNetworkFailure() {
		Throwable unknownHost = new ConnectException().initCause(
			new ConnectException().initCause(new UnresolvedAddressException()));
		assertEquals(I18NConstants.REASON_UNKNOWN_HOST, reasonKey(unknownHost));

		Throwable timeout = new HttpConnectTimeoutException("HTTP connect timed out").initCause(
			new ConnectException("HTTP connect timed out"));
		assertEquals(I18NConstants.REASON_TIMEOUT, reasonKey(timeout));
	}

	public void testReasonKeyNetworkFailureOverWrapperMessage() {
		assertEquals(I18NConstants.REASON_NO_CONNECTION,
			reasonKey(new RuntimeException("Request to X failed", new ConnectException())));
	}

	public void testReasonKeyI18NFailureOverNetworkFailure() {
		ResKey key = I18NConstants.ERROR_RELOAD_REFUSED;
		assertEquals(key, reasonKey(new I18NRuntimeException(key, new ConnectException())));

		// Also a message for the user below the exception of the network.
		assertEquals(key, reasonKey(new HttpTimeoutException("timeout").initCause(new I18NRuntimeException(key))));
	}

	public void testReasonKeyOtherNetworkException() {
		assertEquals(ResKey.text("Connection reset"), reasonKey(new SocketException("Connection reset")));
	}

	public void testReasonKeySelfCycleTerminates() {
		Throwable ex = new SelfCausedException("Self");
		assertEquals(ResKey.text("Self"), reasonKey(ex));
		assertEquals(ResKey.text("Self"), reasonsKey(ex));
		assertNull(findI18NFailure(ex));

		I18NRuntimeException i18n = new SelfCausedI18NException(I18NConstants.ERROR_RELOAD_REFUSED);
		assertEquals(I18NConstants.ERROR_RELOAD_REFUSED, reasonKey(i18n));
		assertEquals(I18NConstants.ERROR_RELOAD_REFUSED, reasonsKey(i18n));
	}

	public void testReasonsKeyJoinsAllI18NFailures() {
		ResKey outerKey = I18NConstants.ERROR_RELOAD_REFUSED;
		ResKey innerKey = I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill("inner");
		Throwable ex = new RuntimeException(new I18NRuntimeException(outerKey,
			new RuntimeException("technical", new CheckedI18NException(innerKey, new IOException("io")))));

		assertEquals(I18NConstants.JOIN__A_B.fill(outerKey, innerKey), reasonsKey(ex));
	}

	public void testReasonsKeyDropsDuplicates() {
		ResKey key = I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill("same");
		Throwable ex = new I18NRuntimeException(key,
			new RuntimeException(new CheckedI18NException(I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill("same"))));

		assertEquals(key, reasonsKey(ex));

		ResKey other = I18NConstants.ERROR_RELOAD_REFUSED;
		Throwable three = new I18NRuntimeException(key,
			new I18NRuntimeException(other, new CheckedI18NException(key)));
		assertEquals(I18NConstants.JOIN__A_B.fill(key, other), reasonsKey(three));
	}

	/** A reason that the outer message names itself is not joined to it once more. */
	public void testReasonsKeyDropsFilledInReason() {
		I18NRuntimeException inner = new I18NRuntimeException(I18NConstants.ERROR_RELOAD_REFUSED);
		ResKey outerKey = I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill(reasonKey(inner));

		assertEquals(outerKey, reasonsKey(new I18NRuntimeException(outerKey, inner)));
	}

	public void testReasonsKeyWithoutI18NFailure() {
		Throwable[] samples = {
			new RuntimeException(new IOException("Connection refused")),
			new RuntimeException("", new ConnectException()),
			new IllegalStateException("Plain"),
		};
		for (Throwable ex : samples) {
			assertEquals(reasonKey(ex), reasonsKey(ex));
		}
	}

	public void testReasonTranslatesInThreadLocale() throws Exception {
		ResKey key = I18NConstants.ERROR_RELOADABLE_UNKNOWN__NAME.fill("x");
		Throwable ex = new RuntimeException(new I18NRuntimeException(key));

		ThreadContext.inSystemContext(TestExceptionUtil.class, () -> {
			String[] english = new String[1];
			String[] german = new String[1];
			BasicTestCase.executeInLocale(Locale.ENGLISH, () -> english[0] = reason(ex));
			BasicTestCase.executeInLocale(Locale.GERMAN, () -> german[0] = reason(ex));

			assertEquals(ResourcesModule.getInstance().getBundle(Locale.ENGLISH).getString(key), english[0]);
			assertEquals(ResourcesModule.getInstance().getBundle(Locale.GERMAN).getString(key), german[0]);
			assertContains(english[0], "\"x\"");
			assertFalse("Not translated per locale: " + english[0], english[0].equals(german[0]));

			String[] plain = new String[1];
			BasicTestCase.executeInLocale(Locale.GERMAN,
				() -> plain[0] = reason(new RuntimeException(new IOException("Connection refused"))));
			assertEquals("Connection refused", plain[0]);
			return null;
		});
	}

	private static class CheckedI18NException extends I18NException {
		CheckedI18NException(ResKey key) {
			super(key);
		}

		CheckedI18NException(ResKey key, Throwable cause) {
			super(key, cause);
		}
	}

	private static class SelfCausedException extends RuntimeException {
		SelfCausedException(String message) {
			super(message);
		}

		@Override
		public synchronized Throwable getCause() {
			return this;
		}
	}

	private static class SelfCausedI18NException extends I18NRuntimeException {
		SelfCausedI18NException(ResKey key) {
			super(key);
		}

		@Override
		public synchronized Throwable getCause() {
			return this;
		}
	}

	private static void assertContains(String actualString, CharSequence... expectedParts) {
		assertTrue((expectedParts != null) && (expectedParts.length > 0));
		for (CharSequence expectedPart : expectedParts) {
			assertTrue(actualString.contains(expectedPart));
		}
	}

	/**
	 * Suite with the {@link ResourcesModule} for resolving the tested reasons.
	 */
	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestExceptionUtil.class), ResourcesModule.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE));
	}

}
