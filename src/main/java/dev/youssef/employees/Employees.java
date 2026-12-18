package dev.youssef.employees;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/employees")
class Employees {
    private final JdbcClient db;

    Employees(JdbcClient db) { this.db = db; }

    record Details(@NotBlank @Size(max=100) String name,
                   @NotBlank @Email @Size(max=254) String email,
                   @NotBlank @Size(max=80) String department) {
        String normalizedEmail() { return email.toLowerCase(Locale.ROOT); }
    }
    record Employee(UUID id, String name, String email, String department, boolean active, long version) {}

    @GetMapping
    List<Employee> list(@RequestParam(defaultValue="0") int page,
                        @RequestParam(defaultValue="20") int size,
                        @RequestParam(defaultValue="false") boolean includeInactive) {
        if (size < 1 || size > 100 || page < 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        return db.sql("SELECT * FROM employees WHERE active OR ? ORDER BY name,id LIMIT ? OFFSET ?")
            .params(includeInactive, size, (long) page * size).query(Employee.class).list();
    }

    @GetMapping("/{id}")
    Employee get(@PathVariable UUID id) {
        return db.sql("SELECT * FROM employees WHERE id=?").param(id).query(Employee.class)
            .optional().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @PostMapping
    @Transactional
    ResponseEntity<Employee> create(@Valid @RequestBody Details input) {
        UUID id = UUID.randomUUID();
        db.sql("INSERT INTO employees(id,name,email,department) VALUES (?,?,?,?)")
            .params(id, input.name().strip(), input.normalizedEmail(), input.department().strip()).update();
        return ResponseEntity.created(URI.create("/employees/" + id)).body(get(id));
    }

    @PutMapping("/{id}")
    @Transactional
    Employee update(@PathVariable UUID id, @RequestParam long version, @Valid @RequestBody Details input) {
        int changed = db.sql("""
            UPDATE employees SET name=?,email=?,department=?,version=version+1
            WHERE id=? AND version=? AND active
            """).params(input.name().strip(), input.normalizedEmail(), input.department().strip(), id, version).update();
        return afterWrite(id, changed);
    }

    @DeleteMapping("/{id}")
    @Transactional
    Employee deactivate(@PathVariable UUID id, @RequestParam long version) {
        int changed = db.sql("UPDATE employees SET active=false,version=version+1 WHERE id=? AND version=? AND active")
            .params(id, version).update();
        return afterWrite(id, changed);
    }

    private Employee afterWrite(UUID id, int changed) {
        Employee employee = get(id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.CONFLICT, "Stale version or inactive employee");
        return employee;
    }

    @ExceptionHandler(DuplicateKeyException.class)
    ProblemDetail duplicate() {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, "Email already registered");
    }
}
