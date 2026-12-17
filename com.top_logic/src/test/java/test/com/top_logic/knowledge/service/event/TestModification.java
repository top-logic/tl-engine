/*
 * SPDX-FileCopyrightText: 2020 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.event;

import static test.com.top_logic.basic.BasicTestCase.*;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.dob.DataObjectException;
import com.top_logic.knowledge.service.event.Modification;

/**
 * Tests for {@link Modification}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@SuppressWarnings("javadoc")
public class TestModification extends TestCase {

	private static class AddModification<T> implements Modification {

		final List<T> _list;

		final T _obj;

		AddModification(List<T> l, T obj) {
			_list = l;
			_obj = obj;

		}

		@Override
		public void execute() throws DataObjectException {
			_list.add(_obj);
		}

	}

	public void testComposeAndThen() {
		List<String> tmp = new ArrayList<>();
		Modification before = new AddModification<>(tmp, "first");
		Modification after = new AddModification<>(tmp, "second");

		before.andThen(after).execute();
		assertEquals(list("first", "second"), tmp);
		tmp.clear();

		after.andThen(before).execute();
		assertEquals(list("second", "first"), tmp);
		tmp.clear();

		after.compose(before).execute();
		assertEquals(list("first", "second"), tmp);
		tmp.clear();

		before.compose(after).execute();
		assertEquals(list("second", "first"), tmp);
		tmp.clear();

		before.compose(Modification.NONE).execute();
		assertEquals(list("first"), tmp);
		tmp.clear();
		before.andThen(Modification.NONE).execute();
		assertEquals(list("first"), tmp);
		tmp.clear();

		Modification.NONE.compose(before).execute();
		assertEquals(list("first"), tmp);
		tmp.clear();
		Modification.NONE.andThen(before).execute();
		assertEquals(list("first"), tmp);
		tmp.clear();

	}

	public void testAndThenKeepsIntermediateResult() {
		List<String> tmp = new ArrayList<>();
		Modification m1 = new AddModification<>(tmp, "1");
		Modification m2 = new AddModification<>(tmp, "2");
		Modification m3 = new AddModification<>(tmp, "3");
		Modification m4 = new AddModification<>(tmp, "4");

		Modification pair = m1.andThen(m2);
		Modification chain = pair.andThen(m3);
		Modification longerChain = chain.andThen(m4);
		Modification otherChain = chain.andThen(m1);

		pair.execute();
		assertEquals(list("1", "2"), tmp);
		tmp.clear();

		chain.execute();
		assertEquals(list("1", "2", "3"), tmp);
		tmp.clear();

		longerChain.execute();
		assertEquals(list("1", "2", "3", "4"), tmp);
		tmp.clear();

		otherChain.execute();
		assertEquals(list("1", "2", "3", "1"), tmp);
		tmp.clear();
	}

	public void testAndThenChain() {
		List<String> tmp = new ArrayList<>();
		Modification m1 = new AddModification<>(tmp, "1");
		Modification m2 = new AddModification<>(tmp, "2");
		Modification m3 = new AddModification<>(tmp, "3");

		Modification chain = m1.andThen(m2).andThen(m3);
		Modification doubled = chain.andThen(chain);

		doubled.execute();
		assertEquals(list("1", "2", "3", "1", "2", "3"), tmp);
		tmp.clear();

		chain.execute();
		assertEquals(list("1", "2", "3"), tmp);
		tmp.clear();
	}

	public void testAndThenNone() {
		Modification m1 = new AddModification<>(new ArrayList<>(), "1");
		Modification pair = m1.andThen(m1);
		Modification chain = pair.andThen(m1);

		assertSame(pair, pair.andThen(Modification.NONE));
		assertSame(chain, chain.andThen(Modification.NONE));
	}

	public void testAndThenNull() {
		Modification m1 = new AddModification<>(new ArrayList<>(), "1");
		Modification pair = m1.andThen(m1);
		Modification chain = pair.andThen(m1);

		for (Modification modification : list(m1, pair, chain)) {
			try {
				modification.andThen(null);
				fail("Expected NullPointerException.");
			} catch (NullPointerException ex) {
				// Expected.
			}
		}
	}

}
