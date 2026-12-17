package org.firstinspires.ftc.teamcode.opmode;

import android.content.Context;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.qualcomm.robotcore.util.WebHandlerManager;
import fi.iki.elonen.NanoHTTPD;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.firstinspires.ftc.ftccommon.external.WebHandlerRegistrar;

/** Network handlers queue intent; only the OpMode loop may command hardware. */
public final class PanelsShotTuningWeb {
    private static final Gson JSON = new GsonBuilder().serializeNulls().create();
    private static volatile Channel active;
    enum Action {
        POLLEN, NECTAR, PLUS_ONE, PLUS_FIVE, MINUS_ONE, MINUS_FIVE, SET_SPEED,
        SHOOTER, INTAKE, BLOCKER, HIVE_UP, HIVE_DOWN, START_BURST, FINISH_BURST,
        HIT, MISS, HIGH, LOW, NOT_FIRED, UNDO, CLEAR_TRIAL, CLEAR_CSV, RETRY_SAVE, STOP_ALL
    }

    static final class Command {
        final String id;
        final Action action;
        final int trialId;
        final double speedPercent;
        Command(String id, Action action, int trialId) {
            this(id, action, trialId, Double.NaN);
        }

        Command(String id, Action action, int trialId, double speedPercent) {
            this.id = id;
            this.action = action;
            this.trialId = trialId;
            this.speedPercent = speedPercent;
        }
    }

    static final class Channel {
        final String token = UUID.randomUUID().toString();
        private final ArrayDeque<Command> pending = new ArrayDeque<>();
        private final LinkedHashSet<String> received = new LinkedHashSet<>();
        private final ArrayDeque<String> completed = new ArrayDeque<>();
        private boolean open = true;
        volatile String status = "{\"running\":false,\"message\":\"Waiting for START\"}";

        synchronized boolean enqueue(Command command) {
            if (!open) return false;
            if (received.contains(command.id)) return true;
            if (pending.size() >= 32) return false;
            received.add(command.id);
            if (received.size() > 128) received.remove(received.iterator().next());
            pending.add(command);
            return true;
        }

        synchronized List<Command> drain() {
            List<Command> commands = new ArrayList<>(pending);
            pending.clear();
            return commands;
        }

        synchronized void acknowledge(Command command) {
            completed.add(command.id);
            if (completed.size() > 32) completed.removeFirst();
        }

        synchronized void publish(Map<String, Object> data) {
            data.put("token", token);
            data.put("completedCommands", new ArrayList<>(completed));
            status = JSON.toJson(data);
        }

        synchronized void close() { open = false; pending.clear(); }
    }

    static Channel attach() {
        if (active != null) active.close();
        active = new Channel();
        return active;
    }

    @WebHandlerRegistrar
    public static void registerWebHandlers(Context context, WebHandlerManager manager) {
        manager.register("/projectile-tuning/state", request -> {
            Channel channel = active;
            return response(NanoHTTPD.Response.Status.OK, "application/json",
                    channel == null ? "{\"running\":false,\"message\":\"Initialize Blue Panels Shooter Tuning\"}"
                            : channel.status);
        });
        manager.register("/projectile-tuning/command", request -> {
            if (request.getMethod() == NanoHTTPD.Method.OPTIONS) {
                return response(NanoHTTPD.Response.Status.OK, "text/plain", "");
            }
            if (request.getMethod() != NanoHTTPD.Method.POST) {
                return response(NanoHTTPD.Response.Status.METHOD_NOT_ALLOWED, "text/plain", "Use POST");
            }
            Map<String, String> params = request.getParms();
            Channel channel = active;
            if (channel == null || !channel.token.equals(params.get("token"))) {
                return response(NanoHTTPD.Response.Status.CONFLICT, "text/plain", "Session changed; refresh status");
            }
            try {
                String id = params.get("id");
                if (id == null || !id.matches("[A-Za-z0-9-]{1,64}")) throw new IllegalArgumentException();
                Action action = Action.valueOf(params.get("action"));
                double speedPercent = Double.NaN;
                if (action == Action.SET_SPEED) {
                    speedPercent = Double.parseDouble(params.get("speed"));
                    if (!(speedPercent >= 1 && speedPercent <= 100)) throw new IllegalArgumentException();
                }
                Command command = new Command(id, action, Integer.parseInt(params.get("trial")), speedPercent);
                if (!channel.enqueue(command)) {
                    return response(NanoHTTPD.Response.Status.CONFLICT, "text/plain", "Tuner stopped or queue full");
                }
                return response(NanoHTTPD.Response.Status.ACCEPTED, "application/json", "{\"queued\":true}");
            } catch (IllegalArgumentException | NullPointerException exception) {
                return response(NanoHTTPD.Response.Status.BAD_REQUEST, "text/plain", "Invalid tuner command");
            }
        });
        manager.register("/projectile-shots.csv", request -> {
            try {
                String filename = request.getParms().get("session");
                NanoHTTPD.Response csv = response(NanoHTTPD.Response.Status.OK, "text/csv; charset=utf-8",
                        ProjectileShotLog.export(context, filename));
                csv.addHeader("Content-Disposition", "attachment; filename=projectile-shots.csv");
                return csv;
            } catch (IOException exception) {
                return response(NanoHTTPD.Response.Status.INTERNAL_ERROR, "text/plain", "Unable to read shot files");
            }
        });
    }

    private static NanoHTTPD.Response response(NanoHTTPD.Response.Status status, String mime, String body) {
        NanoHTTPD.Response response = NanoHTTPD.newFixedLengthResponse(status, mime, body);
        response.addHeader("Cache-Control", "no-store");
        response.addHeader("Access-Control-Allow-Origin", "*");
        response.addHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        return response;
    }
}
