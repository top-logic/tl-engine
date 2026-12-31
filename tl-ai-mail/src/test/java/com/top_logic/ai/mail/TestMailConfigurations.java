/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mail;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import junit.framework.Test;
import junit.framework.TestSuite;

import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.AliasManager;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.io.Content;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.TypedRuntimeModule.ModuleConfiguration;
import com.top_logic.basic.vars.VariableExpander;
import com.top_logic.credential.oauth.ClientSecretAuthentication;
import com.top_logic.service.signin.OAuthSignIn;
import com.top_logic.service.signin.PasswordSignIn;
import com.top_logic.service.signin.ServiceSignInService;
import com.top_logic.util.model.ModelService;

/**
 * Test of the configurations of mail providers the module ships, with and without their variables. No
 * request leaves the machine.
 */
@SuppressWarnings("javadoc")
public class TestMailConfigurations extends BasicTestCase {

	private static final String CONF = "/WEB-INF/conf/";

	private static final String ACCOUNT = "mail-account";

	private static final String MICROSOFT_365 = "mail-microsoft365";

	private static final String OUTLOOK_COM = "mail-outlook-com";

	private static final String GMAIL = "mcp-gmail";

	private static final String MICROSOFT_SCOPE = "https://outlook.office.com/IMAP.AccessAsUser.All"
		+ " https://outlook.office.com/SMTP.Send offline_access";

	/** The value of an alias that comes from the environment. */
	private static final Pattern VARIABLE = Pattern.compile("\\$\\{env:([a-z0-9_]+):([^}]*)\\}");

	private MailboxService _service;

	@Override
	protected void tearDown() throws Exception {
		if (_service != null) {
			_service.shutDown();
		}
		super.tearDown();
	}

	/** Without the variables, the application starts, and there is no provider. */
	public void testWithoutVariables() throws Exception {
		start(Map.of(), ACCOUNT, MICROSOFT_365, OUTLOOK_COM);
		assertFalse(_service.hasProviders());
		for (String name : List.of("mailbox", "microsoft365", "outlook-com")) {
			assertNull(ServiceSignInService.getInstance().getService(name));
		}
	}

	public void testAccount() throws Exception {
		start(Map.of("tl_mailbox_imap_host", "imap.example.com", "tl_mailbox_smtp_host", "smtp.example.com",
			"tl_mailbox_label", "Example mail"), ACCOUNT);
		MailProvider.Config provider = provider("mailbox");
		assertServer("imap.example.com", 993, MailSecurity.TLS, provider.getImap());
		assertServer("smtp.example.com", 465, MailSecurity.TLS, provider.getSmtp());
		assertEquals(PasswordSignIn.class, provider.getSignIn().getImplementationClass());
		assertFalse(provider.getStoresSentMails());
		assertNotNull(ServiceSignInService.getInstance().getService("mailbox"));
	}

	public void testAccountWithOwnPorts() throws Exception {
		start(Map.of("tl_mailbox_imap_host", "localhost", "tl_mailbox_imap_port", "1143", "tl_mailbox_imap_security", "NONE",
			"tl_mailbox_smtp_host", "localhost", "tl_mailbox_smtp_port", "587", "tl_mailbox_smtp_security", "STARTTLS"),
			ACCOUNT);
		assertServer("localhost", 1143, MailSecurity.NONE, provider("mailbox").getImap());
		assertServer("localhost", 587, MailSecurity.STARTTLS, provider("mailbox").getSmtp());
	}

	/** An organization and personal accounts at the same time, each with its own client and tenant. */
	public void testBothMicrosoftProviders() throws Exception {
		start(Map.of("tl_m365_mail_client_id", "client-1", "tl_m365_mail_tenant", "tenant-1",
			"tl_outlook_mail_client_id", "client-2"), MICROSOFT_365, OUTLOOK_COM);
		assertTrue(_service.hasProviders());

		MailProvider.Config organization = provider("microsoft365");
		assertServer("outlook.office365.com", 993, MailSecurity.TLS, organization.getImap());
		assertServer("smtp.office365.com", 587, MailSecurity.STARTTLS, organization.getSmtp());
		assertMicrosoft(organization, "client-1", "tenant-1", "tl_m365_mail_client_secret");

		MailProvider.Config personal = provider("outlook-com");
		assertServer("outlook.office365.com", 993, MailSecurity.TLS, personal.getImap());
		assertServer("smtp-mail.outlook.com", 587, MailSecurity.STARTTLS, personal.getSmtp());
		assertMicrosoft(personal, "client-2", "9188040d-6c67-4c5b-b112-36a304b66dad", "tl_outlook_mail_client_secret");

		assertNotNull(ServiceSignInService.getInstance().getService("microsoft365"));
		assertNotNull(ServiceSignInService.getInstance().getService("outlook-com"));
	}

	/** Gmail through its MCP server and the mail providers share the group of the tools. */
	public void testTogetherWithGmail() throws Exception {
		ApplicationConfig.Config application = read(Map.of(), ACCOUNT, GMAIL);
		ToolAccessPolicy policy =
			(ToolAccessPolicy) application.getServices().get(AiToolAccessService.class).getInstance();
		ToolAccessPolicy.GroupMembership group = policy.getToolGroups().get(ToolGroups.MAIL);
		assertNotNull(group.getLabel());
		assertNotNull(group.getDescription());
		assertEquals(List.of("gmail"), TopLogicAgentDefinitions.toNames(group.getServers()));
		assertEquals(1, TopLogicAgentDefinitions.toNames(policy.getAllUsers().getGroups()).stream()
			.filter(ToolGroups.MAIL::equals).count());
	}

	private static void assertServer(String host, int port, MailSecurity security, MailServerConfig server) {
		assertEquals(host, server.getHost());
		assertEquals(port, server.getPort());
		assertEquals(security, server.getSecurity());
	}

	private static void assertMicrosoft(MailProvider.Config provider, String client, String tenant, String secret) {
		OAuthSignIn.Config signIn = (OAuthSignIn.Config) provider.getSignIn();
		assertEquals(client, signIn.getClientId());
		assertEquals("https://login.microsoftonline.com/" + tenant + "/v2.0", signIn.getIssuer());
		assertEquals(MICROSOFT_SCOPE, signIn.getScope());
		assertEquals(ClientSecretAuthentication.class, signIn.getClientAuthentication().getImplementationClass());
		assertTrue(signIn.getClientAuthentication().toString().contains(secret));
		assertTrue("The server stores what it sends.", provider.getStoresSentMails());
	}

	private MailProvider.Config provider(String name) {
		return _service.getConfig().getProviders().get(name);
	}

	/** Starts the service with the given configurations and environment. */
	private void start(Map<String, String> environment, String... names) throws Exception {
		_service = new MailboxService(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			(MailboxService.Config<?>) service(read(environment, names), MailboxService.class));
		_service.startUp();
	}

	private static ManagedClass.ServiceConfiguration<?> service(ApplicationConfig.Config application,
			Class<? extends ManagedClass> service) {
		return (ManagedClass.ServiceConfiguration<?>) application.getServices().get(service).getInstance();
	}

	/** The given configurations on top of that of the application. */
	private static ApplicationConfig.Config read(Map<String, String> environment, String... names) throws Exception {
		ApplicationConfig.Config base = TypedConfiguration.newConfigItem(ApplicationConfig.Config.class);
		for (Class<? extends ManagedClass> service : List.of(MailboxService.class, AiToolAccessService.class,
			McpServerRegistry.class, TopLogicAgentDefinitions.class)) {
			ModuleConfiguration entry = TypedConfiguration.newConfigItem(ModuleConfiguration.class);
			entry.setServiceClass(service);
			entry.setInstance(
				TypedConfiguration.copy(ApplicationConfig.getInstance().getServiceConfiguration(service)));
			base.getServices().put(service, entry);
		}
		VariableExpander expander = AliasManager.getInstance().getExpander().derive();
		List<Content> sources = new ArrayList<>();
		for (String name : names) {
			AliasManager.putVariables(expander, aliases(CONF + name + ".xml", environment));
			sources.add(FileManager.getInstance().getData(CONF + name + ".config.xml"));
		}
		expander.resolveRecursion();
		ConfigurationReader reader = new ConfigurationReader(SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap(ApplicationConfig.ROOT_TAG, base.descriptor()));
		reader.setBaseConfig(base).setSources(sources).setVariableExpander(expander);
		return (ApplicationConfig.Config) reader.read();
	}

	/** The aliases the given file declares, with their values in the given environment. */
	private static Map<String, String> aliases(String file, Map<String, String> environment) throws Exception {
		NodeList entries;
		try (InputStream in = FileManager.getInstance().getData(file).getStream()) {
			entries = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in).getElementsByTagName("entry");
		}
		Map<String, String> result = new HashMap<>();
		for (int n = 0; n < entries.getLength(); n++) {
			Element entry = (Element) entries.item(n);
			Matcher variable = VARIABLE.matcher(entry.getAttribute("value"));
			assertTrue(entry.getAttribute("value"), variable.matches());
			result.put(entry.getAttribute("name"), environment.getOrDefault(variable.group(1), variable.group(2)));
		}
		return result;
	}

	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(new TestMailboxService.KeySetup(
			ServiceTestSetup.createSetup(new TestSuite(TestMailConfigurations.class), ModelService.Module.INSTANCE,
				SecretStoreService.Module.INSTANCE, ServiceSignInService.Module.INSTANCE)));
	}

}
