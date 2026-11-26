/*
 * Copyright (c) 2026 Possehl Secure GmbH. All rights reserved.
 *
 * This software and its source code are the confidential and proprietary
 * information of Possehl Secure GmbH. Unauthorized copying, distribution,
 * modification, or use of this file, via any medium, is strictly prohibited
 * without the prior written permission of Possehl Secure GmbH.
 */

package ps.testcontainer.java;

import com.github.dockerjava.api.command.InspectContainerResponse;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;
import org.testcontainers.utility.MountableFile;

import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Testcontainers wrapper for the OpenDJ image from the Open Identity Platform.
 * LDIF files (classpath resources) are applied via ldapmodify after startup.
 */
public class OpenDJContainer extends GenericContainer<OpenDJContainer> {

  public static final DockerImageName DEFAULT_IMAGE =
      DockerImageName.parse("openidentityplatform/opendj:5.2.0");

  public static final int LDAP_PORT = 1389;
  public static final int LDAPS_PORT = 1636;
  public static final int ADMIN_PORT = 4444;

  private static final String SEED_DIR = "/tmp/seed";
  private static final String OPENDJ_BIN = "/opt/opendj/bin";
  private final List<String> ldifResources = new ArrayList<>();
  private final String bindDn = "cn=Directory Manager";
  private String password = "password";
  private String baseDn = "dc=example,dc=com";

  public OpenDJContainer() {
    this(DEFAULT_IMAGE);
  }

  public OpenDJContainer(DockerImageName image) {
    super(image);
    addExposedPorts(LDAP_PORT, LDAPS_PORT, ADMIN_PORT);
    waitingFor(Wait.forHealthcheck());
    withStartupTimeout(Duration.ofMinutes(3));
  }

  public OpenDJContainer withRootPassword(String password) {
    this.password = password;
    return this;
  }

  public OpenDJContainer withBaseDn(String baseDn) {
    this.baseDn = baseDn;
    return this;
  }

  /** Classpath resource with LDIF entries to add after startup (applied in call order). */
  public OpenDJContainer withLdif(String classpathResource) {
    ldifResources.add(classpathResource);
    return this;
  }

  @Override
  protected void configure() {
    // NOTE: verify BASE_DN / ROOT_PASSWORD against the image's run script
    withEnv("ROOT_PASSWORD", password);
    withEnv("BASE_DN", baseDn);
    for (int i = 0; i < ldifResources.size(); i++) {
      withCopyFileToContainer(
          MountableFile.forClasspathResource(ldifResources.get(i)),
          SEED_DIR + "/" + i + ".ldif"
      );
    }
  }

  @Override
  protected void containerIsStarted(InspectContainerResponse containerInfo) {
    for (int i = 0; i < ldifResources.size(); i++) {
      try {
        ExecResult result = execInContainer(
            OPENDJ_BIN + "/ldapmodify",
            "-h", "localhost",
            "-p", String.valueOf(LDAP_PORT),
            "-D", bindDn,
            "-w", password,
            "-a",
            "-f", SEED_DIR + "/" + i + ".ldif"
        );
        if (result.getExitCode() != 0) {
          throw new IllegalStateException("Loading " + ldifResources.get(i)
                                              + " failed (exit " + result.getExitCode() + "): "
                                              + result.getStderr() + result.getStdout());
        }
      } catch (IOException e) {
        throw new IllegalStateException("Loading " + ldifResources.get(i) + " failed", e);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        throw new IllegalStateException(e);
      }
    }
  }

  public String getLdapUrl() {
    return "ldap://" + getHost() + ":" + getMappedPort(LDAP_PORT);
  }

  public String getBindDn() {
    return bindDn;
  }

  public String getBindPassword() {
    return password;
  }

  public String getBaseDn() {
    return baseDn;
  }
}
