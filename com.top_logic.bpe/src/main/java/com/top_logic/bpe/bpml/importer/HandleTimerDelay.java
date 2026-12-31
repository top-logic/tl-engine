/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.bpe.bpml.importer;

import java.time.DateTimeException;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.xml.XMLStreamUtil;
import com.top_logic.bpe.bpml.exporter.BPMLExporter;
import com.top_logic.bpe.bpml.model.Event;
import com.top_logic.bpe.bpml.model.TimerEventDefinition;
import com.top_logic.xio.importer.binding.ImportContext;
import com.top_logic.xio.importer.handlers.Handler;

/**
 * {@link Handler} reading the time of a BPMN <code>timerEventDefinition</code> to the
 * {@link TimerEventDefinition#getDelayInMillis() delay} of a timer.
 *
 * <p>
 * The delay is the content of the element {@value BPMLExporter#BPMN_TIME_DURATION}, a duration in the
 * format of ISO 8601, see {@link #parseDuration(String)}. An empty element is a timer without a delay.
 * Any other time - a date, a cycle, an expression, a duration in months or years - is an error naming
 * the event.
 * </p>
 */
public class HandleTimerDelay implements Handler {

	/** Years and months are only accepted, if they are zero: They have no fixed length. */
	private static final Pattern DURATION =
		Pattern.compile("P(?:0+Y)?(?:0+M)?(?:(?<weeks>\\d+)W)?(?<rest>(?:\\d+D)?(?:T[0-9HMS.,]+)?)");

	private static final int DAYS_PER_WEEK = 7;

	@Override
	public Object importXml(ImportContext context, XMLStreamReader in) throws XMLStreamException {
		Event event = (Event) context.getVar(ImportContext.SCOPE_VAR);
		String eventName = StringServices.isEmpty(event.getName()) ? event.getExtId() : event.getName();

		String timeForm = in.getLocalName();
		if (!BPMLExporter.BPMN_TIME_DURATION.equals(timeForm)) {
			context.error(in.getLocation(),
				I18NConstants.ERROR_UNSUPPORTED_TIMER__EVENT_FORM.fill(eventName, timeForm));
			XMLStreamUtil.skipUpToMatchingEndTag(in);
			return null;
		}

		String value = in.getElementText().strip();
		if (value.isEmpty()) {
			return null;
		}
		try {
			((TimerEventDefinition) context.getVar(ImportContext.THIS_VAR)).setDelayInMillis(parseDuration(value));
		} catch (DateTimeException | ArithmeticException ex) {
			context.error(in.getLocation(),
				I18NConstants.ERROR_UNSUPPORTED_TIMER_DURATION__EVENT_VALUE.fill(eventName, value));
		}
		return null;
	}

	/**
	 * The length of the given ISO 8601 duration in milliseconds.
	 *
	 * @param value
	 *        A duration in weeks, days, hours, minutes and seconds, e.g. <code>P1DT12H</code>.
	 * @throws DateTimeException
	 *         If the value is not such a duration.
	 * @throws ArithmeticException
	 *         If the duration is too long.
	 */
	public static long parseDuration(String value) {
		Matcher matcher = DURATION.matcher(value);
		if (!matcher.matches()) {
			throw new DateTimeException("Not a duration of fixed length: " + value);
		}

		String weeks = matcher.group("weeks");
		String rest = matcher.group("rest");
		Duration result = weeks == null
			? Duration.ZERO
			: Duration.ofDays(Math.multiplyExact(parseWeeks(weeks), DAYS_PER_WEEK));
		if (weeks == null || !rest.isEmpty()) {
			result = result.plus(Duration.parse("P" + rest));
		}
		return result.toMillis();
	}

	private static long parseWeeks(String weeks) {
		try {
			return Long.parseLong(weeks);
		} catch (NumberFormatException ex) {
			throw new DateTimeException("Too many weeks: " + weeks, ex);
		}
	}

}
