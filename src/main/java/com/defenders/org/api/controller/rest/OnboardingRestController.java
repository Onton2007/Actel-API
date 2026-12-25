package com.defenders.org.api.controller.rest;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.InetAddress;
import java.net.UnknownHostException;

import java.util.HashMap;
import java.util.Map;

@RestController
public class OnboardingRestController {
    /**
     * Vull crear un metode que retorni dades del servidor en forma JSON
     * HA DE RETORNAR UN MAP<key : value>
     * Endpoint: /api/info
     * Metode: infoServerMap
     * Fitxer NO SE'N CREA N ORETORNA HTML SINO NOME SDADES
     */
    @GetMapping("/api/info")
    public Map<String,String> info (){
        Map<String,String> data = new HashMap<>();
        data.put("Title", "Información del servidor");
        data.put("message", "Servidor activo");
        try {
            data.put("IP", InetAddress.getLocalHost().getHostAddress());
        } catch (UnknownHostException error) {
            data.put("IP", "No disponible");
        }
        return data;
    }
}
