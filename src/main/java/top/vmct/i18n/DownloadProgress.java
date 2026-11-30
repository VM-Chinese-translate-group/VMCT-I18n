package top.vmct.i18n;

import java.awt.BorderLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import javax.swing.BorderFactory;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

interface DownloadProgress extends AutoCloseable {
    DownloadProgress NONE = (loaded, total) -> {};

    void transfer(int loaded, int total);

    default void verifying() {}

    @Override
    default void close() {}

    final class Dialog implements DownloadProgress {
        private final EarlyTexts texts;
        private final String target;
        private JDialog window;
        private JLabel details;
        private JProgressBar progress;

        private Dialog(EarlyTexts texts, String target) {
            this.texts = texts;
            this.target = target;
        }

        static DownloadProgress open(Path instance, String target) {
            if (GraphicsEnvironment.isHeadless()) return NONE;
            try {
                Dialog dialog = new Dialog(new EarlyTexts(instance), target);
                onUi(dialog::show);
                return dialog;
            } catch (Exception e) {
                System.err.println("[VMCT i18n] Download dialog unavailable: " + e);
                return NONE;
            }
        }

        private void show() {
            JPanel panel = new JPanel(new BorderLayout(0, 12));
            panel.setBorder(BorderFactory.createEmptyBorder(20, 22, 20, 22));
            JPanel heading = new JPanel(new BorderLayout(0, 6));
            JLabel title = new JLabel(texts.get("downloading"));
            title.setFont(title.getFont().deriveFont(Font.BOLD, 19f));
            heading.add(title, BorderLayout.NORTH);
            details = new JLabel(target);
            heading.add(details, BorderLayout.SOUTH);
            panel.add(heading, BorderLayout.NORTH);
            progress = new JProgressBar(0, 100);
            progress.setStringPainted(true);
            progress.setIndeterminate(true);
            progress.setString(texts.get("starting"));
            panel.add(progress, BorderLayout.CENTER);
            panel.add(new JLabel(texts.get("footer")), BorderLayout.SOUTH);
            window = new JDialog();
            window.setTitle(texts.get("title"));
            window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
            window.setAlwaysOnTop(true);
            window.setResizable(false);
            window.setContentPane(panel);
            window.setSize(500, 200);
            window.setLocationRelativeTo(null);
            window.setVisible(true);
        }

        @Override
        public void transfer(int loaded, int total) {
            int percent = (int) (100L * loaded / total);
            SwingUtilities.invokeLater(() -> {
                details.setText(texts.get("downloading.detail", target, loaded / 1024.0, total / 1024.0));
                progress.setIndeterminate(false);
                progress.setValue(percent);
                progress.setString(percent + "%");
            });
        }

        @Override
        public void verifying() {
            SwingUtilities.invokeLater(() -> {
                progress.setIndeterminate(true);
                progress.setString(texts.get("verifying"));
            });
        }

        @Override
        public void close() {
            SwingUtilities.invokeLater(window::dispose);
        }

        private static void onUi(Runnable action) throws InterruptedException, InvocationTargetException {
            if (SwingUtilities.isEventDispatchThread()) action.run();
            else SwingUtilities.invokeAndWait(action);
        }
    }
}
