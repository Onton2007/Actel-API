package com.defenders.org.api.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

import java.net.InetAddress;
import java.net.UnknownHostException;

@Controller
public class ServerController {
    @GetMapping({"/infoServer", "/infoServerMap"})
    public String getServerInfo(Model model) {
        model.addAttribute("Title", "Información del servidor");
        model.addAttribute("message", "Servidor activo");
        try {
            model.addAttribute("IP", InetAddress.getLocalHost().getHostAddress());
        } catch (UnknownHostException error) {
            model.addAttribute("IP", "No disponible");
        }
        return "infoServer";
    }
}
