// Samples for java.yml. Lines after "ruleid" must be flagged, lines after "ok" must not. Never compiled.
class Samples {
    @PostMapping("/a")
    // ruleid: java-role-from-request
    void roleParam(@RequestParam String role, @AuthenticationPrincipal UserDetails user) {
        people.setRole(user.getUsername(), role);
    }

    @PostMapping("/b")
    void roleBody(@RequestBody Map<String, String> body, @AuthenticationPrincipal UserDetails user) {
        // ruleid: java-role-from-request
        people.setRole(user.getUsername(), body.get("role"));
    }

    // ok: java-role-from-request
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    @PostMapping("/c")
    void adminSetsRole(@RequestParam String role, @RequestParam Long id) {
        people.setRole(id, role);
    }

    @PutMapping("/status")
    Player otherPlayer(@RequestBody Map<String, String> request) {
        // ruleid: java-account-from-request
        return players.findByUid(request.get("uid"));
    }

    @GetMapping("/notes/{userId}")
    // ruleid: java-account-from-request
    List<Note> otherNotes(@PathVariable Long userId) {
        return notes.findByUserId(userId);
    }

    @GetMapping("/checked/{userId}")
    // ok: java-account-from-request
    List<Note> ownNotes(@PathVariable Long userId, @AuthenticationPrincipal UserDetails user) {
        return notes.visibleTo(user.getUsername(), userId);
    }

    @GetMapping("/context/{userId}")
    // ok: java-account-from-request
    List<Note> contextNotes(@PathVariable Long userId) {
        var caller = SecurityContextHolder.getContext().getAuthentication();
        return notes.visibleTo(caller.getName(), userId);
    }

    @GetMapping("/jokes/{jokeId}")
    // ok: java-account-from-request
    Joke joke(@PathVariable Long jokeId) {
        return jokes.findById(jokeId);
    }

    @PostMapping("/person")
    // ruleid: java-account-entity-from-request
    void create(@RequestBody Person person) {
        people.save(person);
    }

    @PostMapping("/person2")
    // ok: java-account-entity-from-request
    void createFromForm(@RequestBody NewPerson form) {
        people.create(form.name(), form.email());
    }

    @GetMapping("/file")
    byte[] file(@RequestParam String filename) throws IOException {
        // ruleid: java-path-from-request
        return Files.readAllBytes(Paths.get("uploads", filename));
    }

    void upload(MultipartFile file) throws IOException {
        // ruleid: java-path-from-request
        file.transferTo(new File("uploads/" + file.getOriginalFilename()));
    }

    @GetMapping("/safe-file")
    byte[] safeFile(@RequestParam String filename) throws IOException {
        Path base = Path.of("uploads").toAbsolutePath();
        // ok: java-path-from-request
        return Files.readAllBytes(base.resolve(Paths.get(filename).getFileName()));
    }

    @GetMapping("/checked-file")
    byte[] checkedFile(@RequestParam String filename) throws IOException {
        Path base = Path.of("uploads").toAbsolutePath();
        Path target = base.resolve(filename).normalize();
        if (!target.startsWith(base)) {
            throw new IllegalArgumentException("outside the folder");
        }
        // ok: java-path-from-request
        return Files.readAllBytes(target);
    }

    void run(String code, ScriptEngine engine) throws Exception {
        // ruleid: java-runs-a-program
        new ProcessBuilder("java", code).start();
        // ruleid: java-runs-a-program
        Runtime.getRuntime().exec(code);
        // ruleid: java-runs-a-program
        engine.eval(code);
        // ok: java-runs-a-program
        runner.submit(code);
    }

    String row(Person person, Grade grade) {
        // ruleid: java-csv-raw-text
        String bad = person.getName() + "," + grade.score();
        // ruleid: java-csv-raw-text
        String worse = String.format("%s,%s\n", person.getUid(), grade.score());
        // ok: java-csv-raw-text
        String good = csvCell(person.getName()) + "," + grade.score();
        // ok: java-csv-raw-text
        String numbers = grade.score() + "," + grade.total();
        return bad + worse + good + numbers;
    }
}
