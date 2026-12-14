package com.example;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;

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
            System.out.println(richiesta);

            Map<String, String> headers = new HashMap<>();
            boolean erroreSintassiHeader = false;
            String rigaHeader;

            while (true) {
                rigaHeader = in.readLine();
                
                if (rigaHeader == null) {
                    System.out.println("[Connessione chiusa prematuramente dal client]");
                    return;
                }

                System.out.println(rigaHeader);

                if (rigaHeader.isEmpty()) {
                    break; 
                }

                int indiceDuePunti = rigaHeader.indexOf(':');
                if (indiceDuePunti <= 0) {
                    erroreSintassiHeader = true;
                } else {
                    String chiave = rigaHeader.substring(0, indiceDuePunti).trim().toLowerCase();
                    String valore = rigaHeader.substring(indiceDuePunti + 1).trim();
                    headers.put(chiave, valore);
                }
            }

            if (erroreSintassiHeader) {
                inviaErrore(out, "400 Bad Request");
                return;
            }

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

            if (!risorsa.startsWith("/") || !versione.startsWith("ARCH/")) {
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

            if (headers.containsKey("user-agent")) {
                System.out.println("[Client identificato: " + headers.get("user-agent") + "]");
            }

            File fileTrovato = null;
            String tipoMime = null;
            String acceptHeader = headers.get("accept");

            boolean usaOrdinePredefinito = (acceptHeader == null || acceptHeader.isEmpty());
            String[] preferenzeAccept = null;

            if (!usaOrdinePredefinito) {
                preferenzeAccept = acceptHeader.split(",");
                for (String pref : preferenzeAccept) {
                    String tipoPulito = pulisciTipoMime(pref);
                    if (tipoPulito.equals("*/*")) {
                        usaOrdinePredefinito = true;
                        break;
                    }
                }
            }

            if (usaOrdinePredefinito) {
                for (String[] rigaTipo : TIPI) {
                    File candidato = new File(cartella, nomeBase + "." + rigaTipo[0]);
                    if (candidato.isFile()) {
                        fileTrovato = candidato;
                        tipoMime = rigaTipo[1];
                        break;
                    }
                }
            } else {
                for (String pref : preferenzeAccept) {
                    String tipoRichiesto = pulisciTipoMime(pref);
                    String extCorrispondente = trovaEstensionePerMime(tipoRichiesto);

                    if (extCorrispondente != null) {
                        File candidato = new File(cartella, nomeBase + "." + extCorrispondente);
                        if (candidato.isFile()) {
                            fileTrovato = candidato;
                            tipoMime = trovaHeaderContentType(extCorrispondente);
                            break;
                        }
                    }
                }
            }

            if (fileTrovato == null) {
                if (!usaOrdinePredefinito && esisteAlmenoUnFormato(nomeBase)) {
                    inviaErrore(out, "406 Not Acceptable");
                } else {
                    inviaErrore(out, "404 Not Found");
                }
                return;
            }

            try {
                byte[] dati = Files.readAllBytes(fileTrovato.toPath());
                String contenuto = new String(dati, StandardCharsets.UTF_8);

                String rigaStato = VERSIONE + " 200 OK";
                out.println(rigaStato);
                out.println("Content-Type: " + tipoMime);
                out.println("Content-Length: " + dati.length);
                out.println();
                out.print(contenuto);
                out.flush();

                System.out.println("-> " + rigaStato + " (" + fileTrovato.getName() + ", " + dati.length + " byte)");
                System.out.println("--------------------------------------------------");
            } catch (IOException e) {
                System.err.println("Errore lettura file: " + e.getMessage());
                inviaErrore(out, "500 Internal Server Error");
            }

        } catch (IOException e) {
            System.err.println("Errore comunicazione client: " + e.getMessage());
        }
    }

    private String pulisciTipoMime(String raw) {
        int idxPuntoVirgola = raw.indexOf(';');
        String soloTipo = (idxPuntoVirgola != -1) ? raw.substring(0, idxPuntoVirgola) : raw;
        return soloTipo.trim().toLowerCase();
    }

    private String trovaEstensionePerMime(String mimeCercato) {
        for (String[] riga : TIPI) {
            String mimeServer = pulisciTipoMime(riga[1]);
            if (mimeServer.equals(mimeCercato)) {
                return riga[0];
            }
        }
        return null;
    }

    private String trovaHeaderContentType(String ext) {
        for (String[] riga : TIPI) {
            if (riga[0].equals(ext)) {
                return riga[1];
            }
        }
        return "application/octet-stream";
    }

    private boolean esisteAlmenoUnFormato(String nomeBase) {
        for (String[] riga : TIPI) {
            if (new File(cartella, nomeBase + "." + riga[0]).isFile()) {
                return true;
            }
        }
        return false;
    }

    private void inviaErrore(PrintWriter out, String stato) {
        String rispostaCompleta = VERSIONE + " " + stato;
        out.println(rispostaCompleta);
        out.println();
        System.out.println("-> " + rispostaCompleta);
        System.out.println("--------------------------------------------------");
    }

    private boolean nomeValido(String nome) {
        return !nome.isEmpty() && !nome.contains(".") && !nome.contains("/") && !nome.contains("\\") && !nome.contains(" ");
    }
}