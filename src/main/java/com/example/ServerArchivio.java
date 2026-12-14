package com.example;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

public class ServerArchivio {
    private static final String VERSIONE = "ARCH/1.0";
    private static final String[][] TIPI = {
        {"txt", "text/plain; charset=utf-8"},
        {"md",  "text/markdown; charset=utf-8"},
        {"csv", "text/csv; charset=utf-8"}
    };

    private final Socket clientSocket;
    private final File cartella;

    public ServerArchivio(Socket clientSocket, File cartella) {
        this.clientSocket = clientSocket;
        this.cartella = cartella;
    }

    public void gestisciRichiesta() {
        try (Socket socket = this.clientSocket;
             BufferedReader in = new BufferedReader(
                     new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
             PrintWriter out = new PrintWriter(
                     new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {

            String richiesta = in.readLine();
            if (richiesta == null) {
                return;
            }

            System.out.println("Richiesta ricevuta: [" + richiesta + "]");

            String richiestaPulita = richiesta.trim();
            if (richiestaPulita.isEmpty()) {
                inviaErrore(out, "400 Bad Request");
                return;
            }

            String[] parti = richiestaPulita.split("\\s+");


            if (parti.length != 3) {
                inviaErrore(out, "400 Bad Request");
                return;
            }

            String comando = parti[0];
            String risorsa = parti[1];
            String versione = parti[2];


            if (!risorsa.startsWith("/")) {
                inviaErrore(out, "400 Bad Request");
                return;
            }


            if (!versione.startsWith("ARCH/")) {
                inviaErrore(out, "400 Bad Request");
                return;
            }

            if (!versione.equals(VERSIONE)) {
                inviaErrore(out, "505 Version Not Supported");
                return;
            }

            if (!comando.equals("LEGGI")) {
                inviaErrore(out, "501 Not Implemented");
                return;
            }

            String nomeBase = risorsa.substring(1);
            if (!nomeValido(nomeBase)) {
                inviaErrore(out, "400 Bad Request");
                return;
            }

            File fileTrovato = null;
            String tipoMime = null;

            for (String[] rigaTipo : TIPI) {
                String ext = rigaTipo[0];
                File candidato = new File(cartella, nomeBase + "." + ext);
                if (candidato.isFile()) {
                    fileTrovato = candidato;
                    tipoMime = rigaTipo[1];
                    break;
                }
            }

            if (fileTrovato == null) {
                inviaErrore(out, "404 Not Found");
                return;
            }

            try {
                byte[] dati = Files.readAllBytes(fileTrovato.toPath());
                String contenuto = new String(dati, StandardCharsets.UTF_8);

                out.println(VERSIONE + " 200 OK");
                out.println("Content-Type: " + tipoMime);
                out.println("Content-Length: " + dati.length);
                out.println();
                out.print(contenuto);
                out.flush();

                System.out.println("File '" + fileTrovato.getName() + "' inviato (" + dati.length + " byte).");
            } catch (IOException e) {
                System.err.println("Errore lettura file: " + e.getMessage());
                inviaErrore(out, "500 Internal Server Error");
            }

        } catch (IOException e) {
            System.err.println("Errore comunicazione client: " + e.getMessage());
        }
    }

    private void inviaErrore(PrintWriter out, String stato) {
        String rispostaCompleta = VERSIONE + " " + stato;
        out.println(rispostaCompleta);
        out.println();
        System.out.println("Risposta inviata: " + rispostaCompleta);
    }

    private boolean nomeValido(String nome) {
        return !nome.isEmpty() && !nome.contains(".") && !nome.contains("/") && !nome.contains("\\") && !nome.contains(" ");
    }
}