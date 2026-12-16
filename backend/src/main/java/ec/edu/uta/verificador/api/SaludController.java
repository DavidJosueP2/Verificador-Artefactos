package ec.edu.uta.verificador.api;

import java.util.Collections;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SaludController {

    @GetMapping("/api/salud")
    public Map<String, String> consultar() {
        return Collections.singletonMap("estado", "disponible");
    }
}
