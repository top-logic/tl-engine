/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.util;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSessionBindingEvent;
import jakarta.servlet.http.HttpSessionBindingListener;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;

import com.top_logic.base.context.SubSessionListener;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.thread.InContext;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.MultiKBContext;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;

/**
 * Test class for {@link TLContext}.
 *
 * @author <a href="mailto:klaus.halfmann@top-logic.com">Klaus Halfmann</a>
 */
public class TestTLContext extends BasicTestCase {

    private TLContext context;

	/** Default CTor, create a test with this Function Name */
	public TestTLContext (String name) {
        super (name);
    }
	
	@Override
	protected void setUp() throws Exception {
		super.setUp();
		
		ThreadContextManager manager = TLContextManager.getManager();
		this.context = (TLContext) manager.newSubSessionContext();
		context.setSessionContext(manager.newSessionContext());
	}
	
	@Override
	protected void tearDown() throws Exception {
		this.context = null;
		super.tearDown();
	}

	public void testListener() {
		class TestingSubSessionListener implements SubSessionListener {

			List<SubSessionContext> _closedContexts = new ArrayList<>();

			@Override
			public void notifySubSessionUnbound(TLSubSessionContext context) {
				if (_closedContexts.contains(context)) {
					fail("Context '" + context + "' must not be closed twice.");
				}
				_closedContexts.add(context);
			}

		}
		TestingSubSessionListener l = new TestingSubSessionListener();
		inThread(new Execution() {

			@Override
			public void run() throws Exception {
				TLContextManager.getSubSession().addUnboundListener(l);
			}
		});
		assertEquals(1, l._closedContexts.size());

	}

	public void testContextClass() {
		/* For the tests in this class it is not needed that the context is a MultiKBContext. But
		 * that context can handle more than one KnowledgeBase, so it is necessary for KnowledgeBase
		 * tests. */
		assertInstanceof("It is expected that the context is a " + MultiKBContext.class, this.context, MultiKBContext.class);
	}

    /**
     *  Test main Features of TLContext.
     */
	public void testMain() {
		TLContext currentContext = TLContext.getContext();

		inThread(new Execution() {

			@Override
			public void run() throws Exception {
				ThreadContextManager.inContext(context, new InContext() {
					@Override
					public void inContext() {
						assertEquals(context, TLContext.getContext());
					}
				});
			}
		});
    
		assertSame("Setting TLContext in different thread has no effects outside that thread.", currentContext,
			TLContext.getContext());
    }

    /** Test some Trivial accessors for better coverage.
     */
    public void testTrivial () throws Exception {
        
        // Do not try this in a running top-logic  ;->
        context.setCurrentLocale(Locale.TRADITIONAL_CHINESE);
        assertEquals(Locale.TRADITIONAL_CHINESE, context.getCurrentLocale());

		for (String timeZoneId : TimeZone.getAvailableIDs()) {
			TimeZone timeZone = TimeZone.getTimeZone(timeZoneId);
			context.setCurrentTimeZone(timeZone);
			assertEquals(timeZone, context.getCurrentTimeZone());
		}
    }

	/**
	 * A job for a request sees the request and the person, and the thread is clean afterwards.
	 */
	public void testInPersonContextOfRequest() {
		Person root = PersonManager.getManager().getRoot();
		HttpServletRequest request = request();
		AtomicBoolean unbound = new AtomicBoolean();

		inPlainThread(() -> {
			String result = TLContextManager.inPersonContext(root, null, request, null, () -> {
				assertSame(request, ThreadContextManager.getInteraction().asRequest());
				assertEquals(root, TLContext.currentUser());
				assertFalse(ThreadContext.isSecurityBypassed());
				listenUnbound(unbound);

				// A nested context keeps the interaction with its request.
				TLContextManager.inPersonContext(null, () -> {
					assertSame(request, ThreadContextManager.getInteraction().asRequest());
					assertNull(TLContext.currentUser());
				});
				assertEquals(root, TLContext.currentUser());
				assertFalse(unbound.get());
				return "result";
			});

			assertEquals("result", result);
			assertNull(ThreadContextManager.getInteraction());
			assertTrue(unbound.get());
		});
	}

	/**
	 * A failing job for a request leaves nothing behind, and its failure reaches the caller.
	 */
	public void testInPersonContextOfRequestFailing() {
		Person root = PersonManager.getManager().getRoot();
		AtomicBoolean unbound = new AtomicBoolean();

		inPlainThread(() -> {
			try {
				TLContextManager.<Void, IOException, RuntimeException> inPersonContext(root, null, request(), null,
					() -> {
						listenUnbound(unbound);
						throw new IOException("Failed on purpose.");
					});
				fail("The failure must reach the caller.");
			} catch (IOException ex) {
				assertEquals("Failed on purpose.", ex.getMessage());
			}
			assertNull(ThreadContextManager.getInteraction());
			assertTrue(unbound.get());
		});
	}

	/**
	 * Within an interaction, a job for a request is refused and not executed; the interaction stays.
	 */
	public void testInPersonContextOfRequestWithinInteraction() {
		Person root = PersonManager.getManager().getRoot();
		AtomicBoolean executed = new AtomicBoolean();

		inPlainThread(() -> ThreadContext.inSystemContext(TestTLContext.class, () -> {
			InteractionContext interaction = ThreadContextManager.getInteraction();
			try {
				TLContextManager.inPersonContext(root, null, request(), null, () -> {
					executed.set(true);
					return null;
				});
				fail("A job for a request needs an interaction of its own.");
			} catch (IllegalStateException ex) {
				assertTrue(ex.getMessage(), ex.getMessage().contains("already has an interaction"));
			}
			assertFalse(executed.get());
			assertSame(interaction, ThreadContextManager.getInteraction());
			assertNull(TLContext.currentUser());
		}));
	}

	/**
	 * Runs the job on a thread without an interaction, as a thread of a servlet container;
	 * {@link #inThread(Execution)} sets up a system context.
	 */
	private static void inPlainThread(Execution job) {
		CompletableFuture<Void> result = new CompletableFuture<>();
		new Thread(() -> {
			try {
				assertNull(ThreadContextManager.getInteraction());
				job.run();
				result.complete(null);
			} catch (Throwable ex) {
				result.completeExceptionally(ex);
			}
		}).start();
		result.join();
	}

	private static void listenUnbound(AtomicBoolean unbound) {
		TLContextManager.getSession().addHttpSessionBindingListener(new HttpSessionBindingListener() {
			@Override
			public void valueUnbound(HttpSessionBindingEvent event) {
				unbound.set(true);
			}
		});
	}

	/** A request that is only identified, not read: looking up its session, say, fails. */
	private static HttpServletRequest request() {
		return (HttpServletRequest) Proxy.newProxyInstance(TestTLContext.class.getClassLoader(),
			new Class<?>[] { HttpServletRequest.class },
			(proxy, method, args) -> switch (method.getName()) {
				case "toString" -> "test request";
				default -> throw new UnsupportedOperationException(method.getName());
			});
	}

    /** Return the suite of Tests to execute */
    public static Test suite () {
		return PersonManagerSetup.createPersonManagerSetup(new TestSuite(TestTLContext.class));
    }
    
}
