/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.Set;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.ContainerElement;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.SwitchElement.SwitchCase;
import com.top_logic.layout.view.model.ChannelObjectObserver;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.search.expr.ReadDenied;

/**
 * Server-side control of {@link SwitchElement}: shows the content of the first {@code <case>} whose
 * predicate matches the input channel's current value (or the {@code <default>} content), and swaps
 * to a different case's content when the matching case changes.
 *
 * <p>
 * Re-evaluation is triggered by a new input channel value, and by a change of the input object
 * itself: a predicate typically decides by one of its attributes, which can be edited while the
 * channel keeps pointing to the same object. A {@link ChannelObjectObserver} therefore observes the
 * input object in the {@link ModelScope}, along with the optionally configured
 * {@link SwitchElement.Config#getObservedTypes() observed types}. While the input object is
 * deleted, the observer reports no change, so no case predicate is evaluated over it: the shown
 * case stays until the channel delivers its next value.
 * </p>
 *
 * <p>
 * The previously shown content is disposed on a case change, see {@link ReactContentSwapControl}.
 * Within a single case, the content is bound to its own channels and updates itself - the switch
 * does not rebuild while the matching case stays the same, unless it is configured to rebuild for
 * every new input value. While the page of the switch is covered by another one, no content is
 * built: the case needed is built when the switch is displayed again. While no case matches and there
 * is no {@code <default>}, the switch is hidden.
 * </p>
 */
public class ReactSwitchControl extends ReactContentSwapControl {

	/**
	 * Segment by which the content of a case extends the {@link ViewContext#getPersonalizationKey()
	 * personalization key}, followed by the segment of the case.
	 */
	private static final String SWITCH_SEGMENT = "switch";

	/**
	 * Segment naming the default branch, shown while no case matches.
	 */
	private static final String DEFAULT_SEGMENT = "default";

	/**
	 * Segment naming the empty branch shown while a test reads a value the user must not read, see
	 * {@link #DENIED}.
	 */
	private static final String DENIED_SEGMENT = "denied";

	/**
	 * The {@link #selectIndex(Object) index} selected where a test reads a value the user must not
	 * read ({@link ReadDenied}): neither a case nor the {@code <default>} is shown, but nothing.
	 */
	private static final int DENIED = -2;

	private final ViewChannel _input;

	private final List<SwitchCase> _cases;

	private final List<UIElement> _default;

	private final ChannelObjectObserver _inputObserver;

	private final boolean _rebuild;

	/** The input value the shown content was built for. */
	private Object _shownValue;

	private int _activeIndex = -1;

	/**
	 * Creates a new {@link ReactSwitchControl}.
	 *
	 * @param context
	 *        The context used to build case content controls.
	 * @param input
	 *        The channel whose value selects the visible case.
	 * @param cases
	 *        The cases in evaluation order.
	 * @param defaultContent
	 *        The content shown when no case matches (may be empty).
	 * @param observedTypes
	 *        Types whose object changes trigger a re-evaluation in addition to the input object
	 *        (may be empty).
	 * @param rebuild
	 *        Whether the content is built anew for every new input value, see
	 *        {@link SwitchElement.Config#getRebuild()}.
	 */
	ReactSwitchControl(ViewContext context, ViewChannel input, List<SwitchCase> cases,
			List<UIElement> defaultContent, Set<TLStructuredType> observedTypes, boolean rebuild) {
		super(context);
		_rebuild = rebuild;
		_input = input;
		_cases = cases;
		_default = defaultContent;
		_inputObserver = new ChannelObjectObserver(List.of(input), observedTypes, this::inputObjectChanged);

		Registration inputRegistration = _input.addListener((sender, oldValue, newValue) -> renderActive());
		addCleanupAction(inputRegistration::dispose);

		addAttachListener(() -> _inputObserver.attach(getViewContext().getModelScope()));
		addDetachListener(_inputObserver::detach);

		renderActive();
		announceWithheld();
	}

	private void announceWithheld() {
		for (int i = 0; i <= _cases.size(); i++) {
			List<UIElement> content = content(i);
			if (i != _activeIndex && !content.isEmpty()) {
				ViewContext contentContext = contentContext(i);
				String caseId = caseId(i);
				ViewBuildObserver.announceWithheld(contentContext,
					() -> createContent(content, contentContext, caseId));
			}
		}
	}

	/**
	 * Re-evaluates the cases after a change of the input object, which the shown content is not told by
	 * its channels: it may stay until the switch is displayed.
	 */
	private void inputObjectChanged() {
		if (!isDisplayPending()) {
			renderActive();
		}
	}

	@Override
	protected void beforeContentDisplayed() {
		super.beforeContentDisplayed();
		renderActive();
	}

	private void renderActive() {
		if (isDisposed()) {
			return;
		}
		Object value = _input.get();
		int index = selectIndex(value);
		if (index == _activeIndex && hasContent() && !(_rebuild && value != _shownValue)) {
			// The matching case is unchanged; its content is bound to the channel and updates itself.
			return;
		}
		if (isDisplayPending()) {
			dropContent();
			return;
		}
		_activeIndex = index;
		_shownValue = value;

		showContent(content(index), contentContext(index), caseId(index));
	}

	/**
	 * The ID of the case with the given index, {@code null} for the {@code <default>} and for
	 * {@link #DENIED}.
	 */
	private String caseId(int index) {
		return index >= 0 && index < _cases.size() ? _cases.get(index)._id() : null;
	}

	/**
	 * The index of the first case whose test accepts the given value, the index after the last
	 * case for none.
	 *
	 * <p>
	 * Where a test reads a value the user must not read ({@link ReadDenied}), the result is
	 * {@link #DENIED}: the switch shows nothing, neither a case nor the {@code <default>}, which
	 * might be the permissive branch.
	 * </p>
	 */
	private int selectIndex(Object value) {
		for (int i = 0; i < _cases.size(); i++) {
			try {
				if (Boolean.TRUE.equals(_cases.get(i)._test().apply(value))) {
					return i;
				}
			} catch (ReadDenied ex) {
				return DENIED;
			}
		}
		return _cases.size();
	}

	/**
	 * The content shown for the given {@link #selectIndex(Object) index}: that of the case, the
	 * {@code <default>} for the index after the last case, nothing for {@link #DENIED}.
	 */
	private List<UIElement> content(int index) {
		if (index == DENIED) {
			return List.of();
		}
		return index < _cases.size() ? _cases.get(index)._content() : _default;
	}

	/**
	 * The context the content of the case at the given index is built in, or that of the default
	 * branch for the index after the last case, or that of the empty branch for {@link #DENIED}.
	 *
	 * <p>
	 * The {@link ViewContext#getPersonalizationKey() personalization key} of the content names the
	 * case - by its id, or its index for an anonymous case - or the default branch, so that
	 * stateful elements in two cases keep apart personalizations.
	 * </p>
	 */
	private ViewContext contentContext(int index) {
		String caseSegment = index == DENIED ? DENIED_SEGMENT
			: index < _cases.size() ? ContainerElement.childSegment(_cases.get(index)._id(), index)
			: DEFAULT_SEGMENT;
		return getViewContext().childContext(SWITCH_SEGMENT).childContext(caseSegment)
			.withChildSlotPath(String.valueOf(index));
	}

}
