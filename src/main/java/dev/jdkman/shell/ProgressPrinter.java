package dev.jdkman.shell;

import dev.jdkman.fetch.ProgressEvent;
import dev.jdkman.fetch.ProgressListener;

/** Prints coarse download and extraction milestones to the console. */
final class ProgressPrinter implements ProgressListener {

    private String phase = "";
    private int lastPercent = -1;

    @Override
    public synchronized void onProgress(ProgressEvent event) {
        String current = event.phase() == null ? "" : event.phase();
        if (!current.equals(phase)) {
            phase = current;
            lastPercent = -1;
            switch (current) {
                case "download" -> {
                    if (event.total() > 0 && event.done() >= event.total()
                            && event.message() != null && event.message().contains("cached")) {
                        System.out.println("Using cached archive");
                    } else if (event.message() != null) {
                        System.out.println("Downloading " + event.message());
                    } else {
                        System.out.println("Downloading");
                    }
                }
                case "verify" -> System.out.println("Verifying checksum");
                case "extract" -> System.out.println("Extracting " + Tables.dash(event.message()));
                case "done" -> System.out.println("Done");
                default -> {
                    if (event.message() != null) {
                        System.out.println(event.message());
                    }
                }
            }
        }
        if ("download".equals(current) && event.total() > 0) {
            int percent = (int) Math.min(100, event.done() * 100 / event.total());
            if (percent / 10 != lastPercent / 10) {
                lastPercent = percent;
                System.out.println("  " + percent + "%  "
                        + Tables.size(event.done()) + " / " + Tables.size(event.total()));
            }
        }
    }
}
