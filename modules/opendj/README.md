# testcontainers-opendj

A small [Testcontainers](https://java.testcontainers.org/) module that starts a throwaway
[OpenDJ](https://github.com/OpenIdentityPlatform/OpenDJ) LDAP server in Docker for JUnit tests.

It wraps the maintained `openidentityplatform/opendj` image in a `GenericContainer`, adds a
fluent configuration API and loads LDIF files from the classpath after startup, so each test
class gets a clean directory with known test data.

## Features

- Ready-to-use `OpenDJContainer` (extends `GenericContainer<OpenDJContainer>`)
- Configurable root password and base DN
- Seed data from one or more classpath LDIF files (applied in order via `ldapmodify`)
- Helpers for connection details: LDAP URL, bind DN, bind password, base DN
- Works with JUnit 5 (`@Testcontainers` / `@Container`), JUnit 4 or manual lifecycle

## Requirements

- Java 17+ (adjust to what this project's `pom.xml` targets)
- A running Docker (or compatible) environment reachable by Testcontainers
- Testcontainers 2.x on the test classpath (see [Installation](#installation))

## Installation

Add the module as a test dependency (replace the coordinates with the ones from this
project's `pom.xml`):

```xml
<dependency>
  <groupId>possehl.secure.testcontainers</groupId>
  <artifactId>testcontainers-opendj</artifactId>
  <version>LATEST_VERSION</version>
  <scope>test</scope>
</dependency>
```

For JUnit 5 integration you also need the Testcontainers JUnit extension:

```xml
<dependency>
  <groupId>org.testcontainers</groupId>
  <artifactId>testcontainers-junit-jupiter</artifactId>
  <version>2.0.5</version>
  <scope>test</scope>
</dependency>
```

> With Testcontainers 1.x the artifact is called `junit-jupiter` instead.

## Usage

### 1. LDIF test data

`src/test/resources/ldif/users.ldif`:

```ldif
dn: ou=people,dc=example,dc=com
objectClass: top
objectClass: organizationalUnit
ou: people

dn: uid=jdoe,ou=people,dc=example,dc=com
objectClass: top
objectClass: person
objectClass: organizationalPerson
objectClass: inetOrgPerson
uid: jdoe
cn: John Doe
sn: Doe
mail: jdoe@example.com
userPassword: secret
```

### 2. JUnit 5 test

```java
@Testcontainers
class UserDirectoryTest {

    @Container
    static final OpenDJContainer LDAP = new OpenDJContainer()
            .withBaseDn("dc=example,dc=com")
            .withRootPassword("secret123")
            .withLdif("ldif/users.ldif");

    @Test
    void findsUser() throws Exception {
        Hashtable<String, String> env = new Hashtable<>();
        env.put(Context.INITIAL_CONTEXT_FACTORY, "com.sun.jndi.ldap.LdapCtxFactory");
        env.put(Context.PROVIDER_URL, LDAP.getLdapUrl());
        env.put(Context.SECURITY_AUTHENTICATION, "simple");
        env.put(Context.SECURITY_PRINCIPAL, LDAP.getBindDn());
        env.put(Context.SECURITY_CREDENTIALS, LDAP.getBindPassword());

        InitialDirContext ctx = new InitialDirContext(env);
        try {
            SearchControls sc = new SearchControls();
            sc.setSearchScope(SearchControls.SUBTREE_SCOPE);
            NamingEnumeration<SearchResult> result =
                    ctx.search(LDAP.getBaseDn(), "(uid=jdoe)", sc);
            assertTrue(result.hasMore());
        } finally {
            ctx.close();
        }
    }
}
```

A `static` `@Container` field starts one container per test class. A non-static field
starts a fresh container for every test method (slower, but fully isolated).

### 3. Sharing one container across all test classes (singleton pattern)

```java
public final class SharedLdap {
    public static final OpenDJContainer INSTANCE = new OpenDJContainer()
            .withLdif("ldif/users.ldif");

    static {
        INSTANCE.start(); // stopped automatically by Testcontainers' Ryuk on JVM exit
    }

    private SharedLdap() {}
}
```

### 4. Wiring into application configuration

Typical use with a framework that needs the LDAP URL before it starts, e.g. Spring Boot:

```java
@DynamicPropertySource
static void ldapProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.ldap.urls", LDAP::getLdapUrl);
    registry.add("spring.ldap.base", LDAP::getBaseDn);
    registry.add("spring.ldap.username", LDAP::getBindDn);
    registry.add("spring.ldap.password", LDAP::getBindPassword);
}
```

## API

| Method | Description |
|---|---|
| `new OpenDJContainer()` | Uses the default image (`openidentityplatform/opendj`, pinned tag in `DEFAULT_IMAGE`) |
| `new OpenDJContainer(DockerImageName)` | Use a different image or tag |
| `withRootPassword(String)` | Password of the root user (default `password`) |
| `withBaseDn(String)` | Base DN of the directory (default `dc=example,dc=com`) |
| `withLdif(String)` | Classpath resource with LDIF entries to add after startup; may be called multiple times, applied in call order |
| `getLdapUrl()` | `ldap://host:mappedPort` |
| `getBindDn()` | Root bind DN (`cn=Directory Manager`) |
| `getBindPassword()` | Root password |
| `getBaseDn()` | Configured base DN |
| `getMappedPort(OpenDJContainer.LDAPS_PORT)` | Mapped port for LDAPS (container port 1636) |

Constants: `LDAP_PORT = 1389`, `LDAPS_PORT = 1636`.

## How it works

1. The container starts from the OpenDJ image with `ROOT_PASSWORD` and `BASE_DN` set and
   waits until the LDAP port is listening.
2. Each LDIF resource is copied into the container and added with OpenDJ's `ldapmodify -a`
   tool, using the root DN and password.
3. If an LDIF file cannot be applied, startup fails with an `IllegalStateException`
   containing the tool's output.

## Notes and limitations

- The image's entrypoint decides which environment variables are honoured. If the base DN
  in your tests does not match what you configured, check the image's run script and adjust.
- The LDIF files must not contain the base entry if the image already creates it, and must
  contain it if it does not. A failed import shows which case applies.
- LDAPS uses the image's self-signed certificate by default, so clients need to trust it
  (or skip verification in tests).
- First start pulls the image and sets up the server, which takes a while; the startup
  timeout is set to 3 minutes.
- Test data is not persisted. Every container starts with an empty directory plus your LDIF.

