/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.services.jms;

import java.util.HashMap;
import java.util.Map;

import javax.naming.NamingException;

import jakarta.jms.JMSContext;
import jakarta.jms.JMSException;

import com.top_logic.basic.Logger;
import com.top_logic.basic.col.TupleFactory.Pair;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.ImplementationClassDefault;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.InterfacesCategory;
import com.top_logic.event.infoservice.InfoService;

/**
 * Establishes and manages connections to a JMS messaging system.
 *
 * @author <a href="mailto:simon.haneke@top-logic.com">Simon Haneke</a>
 */
@ServiceDependencies(SecretStoreService.Module.class)
@Label("JMS messaging")
@ServiceCategory.Of(InterfacesCategory.class)
public class JMSService extends ConfiguredManagedClass<JMSService.Config> {

	/**
	 * Interface for the Service, that collects all destination configurations to establish
	 * connactions.
	 */
	public interface Config extends ConfiguredManagedClass.Config<JMSService> {
		/**
		 * A map of all created destination configurations.
		 * 
		 * @return a map of String name to {@link DestinationConfig}
		 */
		@Key(DestinationConfig.NAME_ATTRIBUTE)
		Map<String, DestinationConfig> getDestinationConfigs();
	}

	/**
	 * A {@link DestinationConfig} contains all relevant properties that are needed for a
	 * connection.
	 */
	@DisplayOrder({ DestinationConfig.NAME_ATTRIBUTE,
		DestinationConfig.MQ_SYSTEM_CLIENT })
	public interface DestinationConfig extends NamedConfigMandatory {
		/**
		 * Configuration name for {@link #getMQSystemClient()}
		 */
		String MQ_SYSTEM_CLIENT = "mq-system-client";

		/**
		 * The configurator for the Message Queue System that is being used.
		 */
		@Mandatory
		@Name(MQ_SYSTEM_CLIENT)
		@ImplementationClassDefault(JNDIMQClient.class)
		PolymorphicConfiguration<? extends MQSystemClient> getMQSystemClient();
	}

	/**
	 * The configuration for the system behind the message queue that runs the queue manager.
	 */
	public interface MQSystemClient {
		/**
		 * Creates a {@link JMSContext} and stores it to be accessible for creation of
		 * {@link Producer}s and {@link Consumer}s.
		 */
		public void setupMQConnection() throws JMSException, NamingException;

		/**
		 * Should be overwritten if the MQ System defines a custom charset property, so it returns
		 * the name of it.
		 */
		default String getCharsetProperty() {
			return null;
		}

		/**
		 * A map of all created producer configurations for the MQ System.
		 * 
		 * @return a map of String name to {@link Producer.Config}
		 */
		public Map<String, Producer.Config<?>> getProducerConfigs();

		/**
		 * A map of all created consumer configurations for the MQ System.
		 * 
		 * @return a map of String name to {@link Consumer.Config}
		 */
		public Map<String, Consumer.Config<?>> getConsumerConfigs();
	}

	private Map<String, Producer> _producers = new HashMap<>();

	private Map<String, Pair<Consumer, Thread>> _consumers = new HashMap<>();

	private JMSClient _mqClient;

	/**
	 * Constructor for the service that establishes connections with the given config.
	 * 
	 * @param context
	 *        The context which can be used to instantiate inner configurations.
	 * @param config
	 *        The configuration for the service.
	 */
	public JMSService(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	protected void startUp() {
		super.startUp();
		for (DestinationConfig config : getConfig().getDestinationConfigs().values()) {
			_mqClient = (JMSClient) TypedConfigUtil.createInstance(config.getMQSystemClient());
			try {
				_mqClient.setupMQConnection();

				for (Producer.Config<?> pconfig : _mqClient.getProducerConfigs().values()) {
					Producer prod = TypedConfigUtil.createInstance(pconfig);
					prod.setup(_mqClient);
					_producers.put(pconfig.getName(), prod);
				}
				for (Consumer.Config<?> cconfig : _mqClient.getConsumerConfigs().values()) {
					Consumer cons = TypedConfigUtil.createInstance(cconfig);
					cons.setup(_mqClient);
					Thread consThread = new Thread(() -> cons.receive());
					consThread.setName("JMS Consumer - " + cconfig.getName());
					consThread.start();
					_consumers.put(cconfig.getName(), new Pair<>(cons, consThread));
				}
			} catch (JMSException | NamingException | RuntimeException ex) {
				InfoService.logError(I18NConstants.ERROR_ESTABLISH_CONNECTION__NAME.fill(config.getName()),
					ex.getMessage(), ex, JMSService.class);
			}
		}
	}

	@Override
	protected void shutDown() {
		_producers = null;
		for (Pair<Consumer, Thread> pair : _consumers.values()) {
			Consumer cons = pair.getFirst();
			Thread thread = pair.getSecond();
			// Closing the consumer ends its blocked receive (which returns null), so the thread is
			// never interrupted: it may be processing a message and accessing the database.
			cons.close();
			Logger.info("Closed consumer of thread " + thread.getName() + ".", JMSService.class);
		}
		_consumers = null;
		if (_mqClient != null) {
			_mqClient.close();
			_mqClient = null;
		}
		super.shutDown();
	}

	/**
	 * Gets and returns the producer from all producers for the given name.
	 * 
	 * @param name
	 *        Name of the Producer
	 * @return The requested Producer
	 */
	public Producer getProducer(String name) {
		return _producers.get(name);
	}

	/**
	 * Gets and returns the consumer from all consumers for the given name.
	 * 
	 * @param name
	 *        Name of the Consumer
	 * @return The requested Consumer, <code>null</code> if there is none with the given name.
	 */
	public Consumer getConsumer(String name) {
		Pair<Consumer, Thread> consumer = _consumers.get(name);
		return consumer == null ? null : consumer.getFirst();
	}

	/**
	 * Singleton reference for {@link JMSService}.
	 */
	public static class Module extends TypedRuntimeModule<JMSService> {

		/**
		 * Singleton {@link JMSService.Module} instance.
		 */
		public static final JMSService.Module INSTANCE = new JMSService.Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<JMSService> getImplementation() {
			return JMSService.class;
		}
	}
}
