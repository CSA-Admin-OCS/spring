# Who may make each request: the evidence

Spring decides who may make a request in three places that nobody reads together: two filter chains in
`SecurityConfig` and `MvcSecurityConfig` (first-match-wins lists of rules), annotations such as `@PreAuthorize` on
some handlers, and checks written inside the handlers themselves. This folder collects what is written down, and checks
the policy against it: `src/main/resources/data/permissions.json`, one file that says who may make each request.

The checks never start the application and never call a controller. The one thing here that runs in the application is
the **shadow check** (`AccessPolicy` and `ShadowAccessFilter`, in `src/main/java/.../security/rbac`): it reads the
policy file and writes a difference to the log, and it never changes an answer. See "The shadow check" below.

## The checks

| Check | What it does | Why it exists | When to run | Takes |
|---|---|---|---|---|
| `ControllerInventoryTest` | Lists every request the controllers answer: method, path, which filter chain's matcher takes the path, the handler, the annotation guards on the method and the class, whether the controller exists only under a profile, and role words found in the class's source. Checks the listing on small controllers written to have known answers, and on this application: every method that carries a mapping annotation is listed, nothing else is, the scan is not empty, a test's own controllers are left out, and reading it twice gives the same listing. | A policy can only be as complete as the list of requests it is checked against. The method and path of each handler are worked out by Spring's own `RequestMappingHandlerMapping`, so this list is the one the running application uses. | After adding or moving a controller, after changing `ControllerInventory`, and before using the inventory to write or check a policy. | about 20 s, most of it the build |
| `ProbeFixtureTest` | Checks the prober on two small filter chains written to have known answers: an open rule, a signed-in rule, a list of roles, one role, the default rule, a page chain that sends a caller with no login to the login page, and that a bad or expired token is treated as no login. | The prober is a tool, and a tool checked only against the application proves nothing: here the right answer is known. | After changing `ProbeContext` or `Probe`. | about 5 s |
| `ReadingTest` | Checks how answers and annotations are read into one vocabulary (`anyone`, `signed_in`, `roles:...`, `nobody`): a single guard call, calls joined by `or` and `and`, a guard on the method over one on the class, `@Secured` and `@RolesAllowed`, and a guard too complex to read, which is listed for a person and not guessed at. Also each kind of finding. | The comparison between the chain, the annotations and the code is only as good as these rules. | After changing `Reading`. | about 2 s |
| `RealChainsProbeTest` | Builds this application's real `SecurityConfig` and `MvcSecurityConfig` in a small context and asks them about every request in the inventory as ten kinds of caller. Checks that no real controller was reached, that every answer is one a chain gives, that the inventory's chain for each path is the chain that takes it, that a bad token is always treated as no login, and that the reading agrees with every route in `SampleLabels`. | This is where the filter chains' rules are read as they run, not as they are written: the rules are first-match-wins, so two lines that look the same can answer differently. `SampleLabels` holds about 80 routes worked out by hand from the rules, so the tool is checked against a person, not against itself. | After changing a rule in either security config, a controller path, or the probe; and before using the report to write or check a policy. | about 15 s, most of it the build |
| `PermissionsPolicyTest` | Checks `permissions.json` against this application: every request the controllers answer is in the file and nothing else is, each request's list says who can make it today (the filter chain's answer, narrowed by the guard annotation), no guard is too complex to read, no request is left that nobody can make, and every role a rule names is declared. Also checks the loader's own rules on small examples: a request in two lists, an undeclared role, a `legacy_open` group with no owner, and a malformed entry are refused. | So the file stays true: a new route, a changed rule or a changed annotation fails here until the file says the same. | After adding or changing a route, a rule in either security config or a guard annotation, and after editing `permissions.json`. | about 15 s, most of it the build |
| `ShadowAccessFilterTest` | Builds the two small fixture chains with the shadow check in them and asks every caller about nine requests. Checks that no answer changes, that the check notes exactly the three requests where the file and the chain differ on purpose (and each caller who is told differently), that a request with no entry is ignored, and that a fault in the check or in the log never changes an answer. | The check sits in a security chain, so a mistake in it could refuse or let through the wrong request. Here the right answers are known. | After changing `AccessPolicy`, `ShadowAccessFilter`, or where either is put in a chain. | about 3 s |
| `AccessPolicyTest` | Checks the file's answer on small examples: open to anyone, a login only, roles; no login, a bad login and a login with no role; the most specific pattern wins; HEAD is asked as GET; a request with no entry has no answer; the switch `rbac.shadow.enabled`; and how often a difference is logged. On this application: every request of the controllers is matched to an entry with the level the file gives that request, and the file loads from the classpath. | The shadow check matches a request to an entry by path pattern, not by looking at the handler, so this is where a wrong match would show. | After changing `AccessPolicy` or the shape of the paths in the file. | about 5 s, most of it the build |
| `ShadowGateTest` | On this application's real chains and its real `permissions.json`: asks every request as every kind of caller and checks that the file is never looser than the chains, that for a request with no guard annotation the file and the chains agree for every caller, that putting the shadow check into both chains changes no answer for any caller on any request, and that the check notes no "would allow" difference and a "would refuse" only for a request with a guard annotation. | **This is the gate for turning enforcement on.** It shows what enforcing the file would change: nothing, except for a request a guard annotation narrows, which the file already describes. | Before any step that makes the file decide, and after changing a rule in either security config, a guard annotation, `permissions.json` or the shadow check. | about 15 s, most of it the build |

```
./mvnw test -Dtest=ControllerInventoryTest
```

To also write the whole inventory (one record for each method and path) so a person can read it:

```
./mvnw test -Dtest=ControllerInventoryTest -Drbac.inventory.out=/a/folder/outside/the/repo/inventory.json
```

The file shows which requests carry no guard. **Write it outside the repository, and do not commit or post it.** The
test refuses a path inside the repository.

## The policy file

`src/main/resources/data/permissions.json` says who may make each request. A request is written `"METHOD /path"`, with
the path as Spring matches it, and is in exactly one list. **The file refuses nobody.** The application reads it at
startup for the shadow check, which only writes a difference to the log, so changing the file changes nothing that a
caller sees. The rules in `SecurityConfig` and `MvcSecurityConfig` still decide.

| List | Who may make the request |
|---|---|
| `public` | Anyone, with or without an account, on purpose. A person puts a request here. |
| `public_restricted` | Anyone, on purpose, but the route runs code or spends a provider's credit, and has been reviewed to run in a sandbox and under a rate limit. |
| `legacy_open` | Anyone, because it is open today and nobody has yet decided that it should be. Groups of requests, each with an `owner`. The aim is for this list to get shorter. |
| `signed_in` | Any signed-in account, whatever its roles. |
| `roles` | Groups of roles with the requests only those roles may make. |

`role_names` declares the roles the file may use, in Spring's own names. The probe asks as each of them, so a role that
is added to the rules has to be declared here.

What the file records is what the application does today: the filter chain's answer, narrowed by `@PreAuthorize` or
another guard annotation on the handler. A check written inside a handler (an account may change only its own record)
stays in the code and is not in the file.

**When you add or change a route:** put its request in the list that says who may make it, and make the security rules
say the same. A new route that anyone can make goes in `legacy_open`, never straight into `public`. Then run
`./mvnw test -Dtest=PermissionsPolicyTest`. To see what the application does today written as a file, to compare with
the committed one:

```
./mvnw test -Dtest=PermissionsPolicyTest -Drbac.policy.draft=/a/folder/outside/the/repo/permissions.json
```

The draft puts every request that anyone can make in `legacy_open`, because the draft cannot know what a person decided:
a request that has since been moved to `public` shows up as a difference, and should stay where it is.

## The shadow check

The first step before the file decides anything: the application compares each request with the file and logs a
difference. Nothing is refused and no answer changes.

- `AccessPolicy` reads `permissions.json` from the classpath once at startup. For a request and a caller it says whether
  the file would allow it. It matches the request to an entry by the path pattern, the most specific winning, as Spring
  does. A request no entry matches (a static file, a socket, an unknown address) is not compared.
- `ShadowAccessFilter` sits in each of the two chains just before the chain's own authorization, so the caller is
  already signed in. It lets the request go on exactly as it would have and then looks at how it ended:
  - **`would refuse`**: the file would refuse the caller, and the application answered it (anything but a 401, a 403 or
    a redirect to the login page);
  - **`would allow`**: the file would allow the caller, and the security layer refused it (a chain rule or a guard
    annotation). A 401 or 403 that a handler writes itself is not counted, because the file does not describe checks
    inside handlers.
- A difference is logged under the logger `rbac.shadow` at `WARN`: the request as the file writes it, the chain, what the
  caller held (roles only, never who they are), and the answer. The first time, then at 10, 100, 1000 and so on, so a
  request that differs a thousand times is a few lines. At most 1000 distinct differences are kept.
- A fault in the check is logged at `ERROR` and the request goes on. If the file cannot be read, the check stays idle.
- To turn it off, set `rbac.shadow.enabled=false`. Where it is off the two chains are exactly what they were.

**Reading the log.** A `would refuse` for a request with no guard annotation means the file is stricter than the
chains: either the file is wrong or a rule is. A `would refuse` for a request with a guard annotation is expected: the
file is the chain's answer narrowed by the annotation, and the log shows the annotation doing its work. A `would allow`
means the file is looser than the application and must be fixed before anything is enforced. `ShadowGateTest` checks
the same things for every request against the real chains, so the log in production is the check for what a test cannot
send: real accounts, real roles, real clients.

## The probe

`RealChainsProbeTest` asks the real filter chains about every request as ten kinds of caller: no login, a bad token,
an expired token, a signed-in account with no role, and one account for each role the application uses (`ROLE_USER`,
`ROLE_STUDENT`, `ROLE_MENTOR`, `ROLE_TEACHER`, `ROLE_ADMIN`, `ROLE_ASSIGNMENT_SYNC`). The API chain reads the token cookie
and the MVC chain reads the session, so a signed-in caller is sent both, as a signed-in browser is. A request that
names no method is asked with each of GET, POST, PUT, DELETE and PATCH.

What each caller got is one of `reached` (the request got through to a controller), `401` or `403`, or
`redirect:/login`. From the answers the probe reads a level: `anyone`, `signed_in` (any signed-in account, even one
with no role), `roles:ROLE_A,ROLE_B`, or `nobody`. It then compares that with the annotation guards and with the role
words in each class, and lists where they differ: a request open at the chain with nothing else guarding it, one open
at the chain and guarded by an annotation or by code, an annotation that allows who the chain refuses (so it never
gets the chance), a chain that lets through who the annotation refuses (so the annotation decides), a route no kind of
caller can reach, and a guard too complex to read.

To also write the full report (every request, what each caller got, its level, its handlers and the findings):

```
./mvnw test -Dtest=RealChainsProbeTest -Drbac.probe.out=/a/folder/outside/the/repo/probe.json
```

**Write it outside the repository, and do not commit or post it.** It shows which requests anyone can make.

### What the probe is, and is not

- It asks the filter chains only. The one controller in the test context is a stand-in that answers "reached" to every
  path and method, so `@PreAuthorize` and the checks inside handlers are **not** run. They are read from source and
  shown next to the chain's answer.
- Two things differ from the running application, on purpose. The rate limiter is switched off, because it decides how
  many requests a caller may make, not who may make one. People are not loaded from a database: a token's subject
  carries the roles the caller is to have.
- Each caller holds one role. An account that holds two roles is not asked.
- The chain's `/error` handling, CORS preflight (`OPTIONS`) and the WebSocket endpoints are not asked.

## What the inventory cannot see

It lists requests that controller methods answer. It does not list, and a person has to look at:

- **WebSocket and STOMP endpoints:** the three WebSocket configurations (`mortevision/archive`,
  `mortevision/nativesocket`, `groups/WebSocketBrokerConfig`) and the `@MessageMapping` handlers in
  `GroupChatWebSocketController`. They are not `@RequestMapping` handlers.
- **Static resources** added in `MvcConfig`, Spring Boot's own `/error` page, and anything registered in code instead
  of by annotation.
- **What a handler decides by itself.** `rolesInCode` is only a word list: the role words that appear in the class's
  source, outside comments and annotations. It cannot say which method the check is in or what it does. Read the class.
- **Whether an annotation guard works.** `@PreAuthorize` and the like are shown as text. They are not evaluated.

A controller that exists only under a profile or a property is listed with its condition; none is conditional today.
