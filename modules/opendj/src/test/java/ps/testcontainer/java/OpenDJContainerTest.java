/*
 * Copyright (c) 2026 Possehl Secure GmbH. All rights reserved.
 *
 * This software and its source code are the confidential and proprietary
 * information of Possehl Secure GmbH. Unauthorized copying, distribution,
 * modification, or use of this file, via any medium, is strictly prohibited
 * without the prior written permission of Possehl Secure GmbH.
 */

package ps.testcontainer.java;

import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.testcontainers.containers.output.Slf4jLogConsumer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.directory.InitialDirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import java.util.Hashtable;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Testcontainers
class OpenDJContainerTest {

  @Container
  static final OpenDJContainer LDAP = new OpenDJContainer()
      .withLogConsumer(new Slf4jLogConsumer(LoggerFactory.getLogger(OpenDJContainerTest.class)))
      .withBaseDn("dc=example,dc=com")
      .withRootPassword("secret123")
      .withLdif("ldif/users.ldif");

  private InitialDirContext connect(String dn, String password) throws Exception {
    Hashtable<String, String> env = new Hashtable<>();
    env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
    env.put(Context.PROVIDER_URL, LDAP.getLdapUrl());
    env.put(Context.SECURITY_AUTHENTICATION, "simple");
    env.put(Context.SECURITY_PRINCIPAL, dn);
    env.put(Context.SECURITY_CREDENTIALS, password);
    return new InitialDirContext(env);
  }

  @Test
  void findsSeededUser() throws Exception {
    InitialDirContext ctx = connect(LDAP.getBindDn(), LDAP.getBindPassword());
    try {
      SearchControls sc = new SearchControls();
      sc.setSearchScope(SearchControls.SUBTREE_SCOPE);
      NamingEnumeration<SearchResult> res =
          ctx.search(LDAP.getBaseDn(), "(uid=jdoe)", sc);
      assertTrue(res.hasMore());
      assertEquals(
          "John Doe",
          res.next().getAttributes().get("cn").get()
      );
    } finally {
      ctx.close();
    }
  }

  @Test
  void userCanBind() throws Exception {
    connect("uid=jdoe,ou=people,dc=example,dc=com", "secret").close();
  }
}