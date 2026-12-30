/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.mail.base;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

import jakarta.mail.Address;
import jakarta.mail.Message;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.base.mail.MailHelper;
import com.top_logic.base.mail.MailHelper.SendMailResult;
import com.top_logic.base.mail.MailSenderService;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.thread.DryRun;
import com.top_logic.basic.thread.DryRun.SkippedCall;
import com.top_logic.basic.thread.ThreadLocalBinding;

/**
 * Test that the {@link MailSenderService} sends no mail in a {@link DryRun}.
 *
 * <p>
 * Nothing listens at the configured port. A mail that is sent nevertheless fails.
 * </p>
 */
public class TestMailInDryRun extends BasicTestCase {

	private static final Integer CLOSED_PORT = 1;

	private static final String SUBJECT = "secret subject";

	private static final String TEXT = "secret text";

	private static final String RECEIVER = "receiver@example.invalid";

	private static final Map<String, Object> SETTINGS = Map.of(
		MailSenderService.Config.ACTIVATED, Boolean.TRUE,
		MailSenderService.Config.SERVER, "localhost",
		MailSenderService.Config.PORT, CLOSED_PORT,
		MailSenderService.Config.LOOKUP_MX_RECORD, Boolean.FALSE,
		MailSenderService.Config.STARTUP_NOTIFICATION_RECEIVERS, Collections.emptyList(),
		MailSenderService.Config.FROM_ADDRESS, "noreply@example.invalid");

	private final DryRun _dryRun = new DryRun();

	private Map<PropertyDescriptor, Object> _savedValues;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		MailSenderService.Config config = serviceConfig();
		_savedValues = new LinkedHashMap<>();
		for (Entry<String, Object> setting : SETTINGS.entrySet()) {
			PropertyDescriptor property = config.descriptor().getProperty(setting.getKey());
			_savedValues.put(property, config.value(property));
			config.update(property, setting.getValue());
		}
		ModuleUtil.INSTANCE.restart(MailSenderService.Module.INSTANCE);
	}

	@Override
	protected void tearDown() throws Exception {
		MailSenderService.Config config = serviceConfig();
		for (Entry<PropertyDescriptor, Object> entry : _savedValues.entrySet()) {
			config.update(entry.getKey(), entry.getValue());
		}
		ModuleUtil.INSTANCE.restart(MailSenderService.Module.INSTANCE);
		super.tearDown();
	}

	/**
	 * A mail sent with the {@link MailHelper} is recorded by its name only.
	 */
	public void testMailHelper() {
		SendMailResult result;
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(_dryRun)) {
			result = sendMail();
		}
		assertTrue(result.toString(), result.isSuccess());
		assertSkippedByName();

		assertFalse("Without a dry run, the mail is sent, which fails without a server.", sendMail().isSuccess());
		assertSkippedByName();
	}

	/**
	 * A message that is passed to the transport directly is recorded, too.
	 */
	public void testMessage() throws Exception {
		MailSenderService service = MailSenderService.getInstance();
		MimeMessage message = service.createEmptyMessage();
		message.setRecipient(Message.RecipientType.TO, new InternetAddress(RECEIVER));
		message.setSubject(SUBJECT);
		message.setText(TEXT);

		List<Address> invalidAddresses = new ArrayList<>();
		try (ThreadLocalBinding<DryRun>.Handle handle = DryRun.bind(_dryRun)) {
			assertTrue(service.send(message, invalidAddresses, false));
		}
		assertEquals(List.of(), invalidAddresses);
		assertSkippedByName();
	}

	private void assertSkippedByName() {
		assertEquals(List.of(new SkippedCall(MailSenderService.SEND_OPERATION, false, List.of())),
			_dryRun.getSkippedCalls());
	}

	private static SendMailResult sendMail() {
		return MailHelper.getInstance().sendSystemMail(List.of(RECEIVER), SUBJECT, TEXT,
			MailHelper.CONTENT_TYPE_HTML_UTF8);
	}

	private static MailSenderService.Config serviceConfig() throws Exception {
		return (MailSenderService.Config) ApplicationConfig.getInstance()
			.getServiceConfiguration(MailSenderService.class);
	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestMailInDryRun.class, MailSenderService.Module.INSTANCE,
				MailHelper.Module.INSTANCE));
	}

}
