package com.example;

import java.io.File;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

public class Main {
    public static void main(String[] args) {
        final int PORTA = 3000;
        File cartella = new File("documenti");

        if (!cartella.exists()) {
            cartella.mkdir();
        }

        try (ServerSocket serverSocket = new ServerSocket(PORTA)) {
            System.out.println("Server avviato sulla porta " + PORTA + "...");
            System.out.println("Cartella documenti: " + cartella.getAbsolutePath());

            while (true) {
                Socket clientSocket = serverSocket.accept();
                ServerArchivio gestore = new ServerArchivio(clientSocket, cartella);
                gestore.gestisciRichiesta();
            }
        } catch (IOException e) {
            System.err.println("Errore avvio server: " + e.getMessage());
        }
    }
}
