package dev.polyloader.installer;

import java.awt.BorderLayout;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.OptionalLong;
import java.util.concurrent.ExecutionException;
import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.UnsupportedLookAndFeelException;
import javax.swing.WindowConstants;

/**
 * The installer window: client (the Minecraft Launcher) or dedicated server, Minecraft version, folder, memory,
 * install and uninstall. When done it shows a system notification and, unless the player unticked it or there are
 * warnings to read, closes.
 */
final class InstallerWindow {

    private final InstallerPayload payload;
    private final Map<String, String> text;
    private final JFrame frame;
    private final JRadioButton client;
    private final JComboBox<String> version;
    private final JTextField directory;
    private final JTextField serverDirectory;
    private final JCheckBox profile;
    private final JComboBox<String> maximumMemory;
    private final JComboBox<String> minimumMemory;
    private final JCheckBox closeWhenDone;
    private final JButton install;
    private final JButton uninstall;
    private final JTextArea log;

    private InstallerWindow(InstallerPayload payload) {
        this.payload = payload;
        this.text = Locale.getDefault().getLanguage().equals("ko") ? KOREAN : ENGLISH;
        frame = new JFrame(text("title").formatted(payload.polyVersion()));
        frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        frame.setIconImage(ProfileIcon.image(64));

        JLabel header =
                new JLabel("PolyLoader " + payload.polyVersion(), new ImageIcon(ProfileIcon.image(48)), JLabel.LEADING);
        header.setFont(header.getFont().deriveFont(Font.BOLD, 20f));
        header.setIconTextGap(12);

        client = new JRadioButton(text("client"), true);
        JRadioButton server = new JRadioButton(text("server"));
        ButtonGroup target = new ButtonGroup();
        target.add(client);
        target.add(server);
        version = new JComboBox<>(payload.minecraftVersions().toArray(String[]::new));
        version.setSelectedItem(payload.newestMinecraftVersion());
        directory = new JTextField(MinecraftDirectories.defaultDirectory().toString(), 34);
        JButton browse = new JButton(text("browse"));
        browse.addActionListener(event -> chooseDirectory(directory));
        serverDirectory = new JTextField(
                Path.of(System.getProperty("user.home"), "PolyLoader Server").toString(), 34);
        JButton browseServer = new JButton(text("browse"));
        browseServer.addActionListener(event -> chooseDirectory(serverDirectory));
        profile = new JCheckBox(text("profile"), true);
        OptionalLong physical = JavaMemory.physicalMegabytes();
        maximumMemory = new JComboBox<>(
                new String[] {text("launcherDefault"), "2G", "3G", "4G", "6G", "8G", "10G", "12G", "16G"});
        maximumMemory.setEditable(true);
        long recommended = JavaMemory.recommendedMaximum(physical);
        if (recommended != 0) {
            maximumMemory.setSelectedItem(JavaMemory.format(recommended));
        }
        minimumMemory = new JComboBox<>(new String[] {text("notSet"), "1G", "2G", "4G"});
        minimumMemory.setEditable(true);
        JLabel memoryHint = new JLabel(
                physical.isPresent()
                        ? text("pcMemory").formatted(Math.round(physical.getAsLong() / 1024.0))
                        : text("memoryHint"));
        profile.addActionListener(event -> {
            maximumMemory.setEnabled(profile.isSelected());
            minimumMemory.setEnabled(profile.isSelected());
        });
        closeWhenDone = new JCheckBox(text("closeWhenDone"), true);
        install = new JButton(text("install"));
        install.addActionListener(event -> run(true));
        uninstall = new JButton(text("uninstall"));
        uninstall.addActionListener(event -> run(false));
        log = new JTextArea(8, 50);
        log.setEditable(false);
        log.setLineWrap(true);
        log.setWrapStyleWord(true);

        // The main view holds only what most players change: the version, the memory, Install. Everything else (the
        // launcher folder, the profile option, starting memory, closing, uninstall, the log) is under "Advanced".
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = constraints();
        c.gridwidth = 3;
        form.add(header, c);
        c.gridwidth = 1;
        c.gridy++;
        form.add(new JLabel(text("target")), c);
        JPanel targets = new JPanel(new BorderLayout(12, 0));
        targets.add(client, BorderLayout.WEST);
        targets.add(server, BorderLayout.CENTER);
        c.gridx = 1;
        form.add(targets, c);
        c.gridx = 0;
        c.gridy++;
        JLabel serverLabel = new JLabel(text("serverDirectory"));
        form.add(serverLabel, c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        form.add(serverDirectory, c);
        c.gridx = 2;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        form.add(browseServer, c);
        c.gridx = 0;
        c.gridy++;
        form.add(new JLabel(text("minecraft")), c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 1;
        form.add(version, c);
        c.gridx = 0;
        c.gridy++;
        c.fill = GridBagConstraints.NONE;
        c.weightx = 0;
        form.add(new JLabel(text("maxMemory")), c);
        c.gridx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        form.add(maximumMemory, c);
        c.gridy++;
        c.fill = GridBagConstraints.NONE;
        form.add(memoryHint, c);

        JPanel advanced = new JPanel(new GridBagLayout());
        GridBagConstraints a = constraints();
        JLabel directoryLabel = new JLabel(text("directory"));
        advanced.add(directoryLabel, a);
        a.gridx = 1;
        a.fill = GridBagConstraints.HORIZONTAL;
        a.weightx = 1;
        advanced.add(directory, a);
        a.gridx = 2;
        a.fill = GridBagConstraints.NONE;
        a.weightx = 0;
        advanced.add(browse, a);
        a.gridx = 0;
        a.gridy++;
        advanced.add(new JLabel(text("minMemory")), a);
        a.gridx = 1;
        a.fill = GridBagConstraints.HORIZONTAL;
        advanced.add(minimumMemory, a);
        a.fill = GridBagConstraints.NONE;
        a.gridy++;
        a.gridwidth = 2;
        advanced.add(profile, a);
        a.gridy++;
        advanced.add(closeWhenDone, a);
        a.gridy++;
        advanced.add(uninstall, a);
        a.gridx = 0;
        a.gridy++;
        a.gridwidth = 3;
        a.fill = GridBagConstraints.BOTH;
        a.weighty = 1;
        advanced.add(new JScrollPane(log), a);
        advanced.setVisible(false);

        // A server needs its folder, so that sits in the main view; the launcher folder, the profile and uninstall
        // belong to the client.
        List<JComponent> serverOnly = List.of(serverLabel, serverDirectory, browseServer);
        List<JComponent> clientOnly = List.of(directoryLabel, directory, browse, profile, uninstall);
        Runnable showTarget = () -> {
            boolean isServer = server.isSelected();
            serverOnly.forEach(component -> component.setVisible(isServer));
            clientOnly.forEach(component -> component.setVisible(!isServer));
            maximumMemory.setEnabled(isServer || profile.isSelected());
            minimumMemory.setEnabled(isServer || profile.isSelected());
            frame.pack();
        };
        client.addActionListener(event -> showTarget.run());
        server.addActionListener(event -> showTarget.run());
        serverOnly.forEach(component -> component.setVisible(false));

        JButton toggle = new JButton(text("advancedShow"));
        toggle.setBorderPainted(false);
        toggle.setContentAreaFilled(false);
        toggle.addActionListener(event -> {
            advanced.setVisible(!advanced.isVisible());
            toggle.setText(text(advanced.isVisible() ? "advancedHide" : "advancedShow"));
            frame.pack();
        });
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.add(toggle, BorderLayout.WEST);
        buttons.add(install, BorderLayout.EAST);

        JPanel content = new JPanel(new BorderLayout(8, 8));
        content.setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        content.add(form, BorderLayout.NORTH);
        content.add(advanced, BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);
        frame.setContentPane(content);
        frame.getRootPane().setDefaultButton(install);
        frame.pack();
        frame.setLocationRelativeTo(null);
    }

    private static GridBagConstraints constraints() {
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.gridx = 0;
        c.gridy = 0;
        return c;
    }

    static void open(InstallerPayload payload) {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (ReflectiveOperationException | UnsupportedLookAndFeelException e) {
            // The default look and feel works as well.
        }
        new InstallerWindow(payload).frame.setVisible(true);
    }

    private String text(String key) {
        return text.get(key);
    }

    private void chooseDirectory(JTextField field) {
        JFileChooser chooser = new JFileChooser(field.getText());
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showOpenDialog(frame) == JFileChooser.APPROVE_OPTION) {
            field.setText(chooser.getSelectedFile().getPath());
        }
    }

    private void run(boolean installing) {
        boolean isServer = !client.isSelected();
        Path folder = Path.of((isServer ? serverDirectory : directory).getText().strip());
        String minecraft = (String) version.getSelectedItem();
        JavaMemory memory;
        try {
            memory = installing && (isServer || profile.isSelected())
                    ? JavaMemory.parse(size(maximumMemory, "launcherDefault"), size(minimumMemory, "notSet"))
                    : JavaMemory.LAUNCHER_DEFAULT;
        } catch (IllegalArgumentException e) {
            JOptionPane.showMessageDialog(frame, e.getMessage(), text("badMemory"), JOptionPane.ERROR_MESSAGE);
            return;
        }
        if (installing && !isServer && MinecraftDirectories.runningLauncher().isPresent()) {
            int answer = JOptionPane.showConfirmDialog(
                    frame,
                    text("launcherRunning"),
                    "PolyLoader",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) {
                return;
            }
        }
        setBusy(true);
        log.setText("");
        boolean withProfile = profile.isSelected();
        new SwingWorker<List<String>, String>() {
            @Override
            protected List<String> doInBackground() throws Exception {
                if (isServer) {
                    return new ServerInstaller(payload, ServerInstaller.httpDownloader())
                            .install(folder, minecraft, memory, this::publish);
                }
                LauncherProfileInstaller installer = new LauncherProfileInstaller(payload, Clock.systemUTC());
                if (installing) {
                    return installer.install(folder, minecraft, withProfile, memory, this::publish);
                }
                installer.uninstall(folder, minecraft, this::publish);
                return List.of();
            }

            @Override
            protected void process(List<String> lines) {
                lines.forEach(line -> log.append(line + "\n"));
            }

            @Override
            protected void done() {
                setBusy(false);
                try {
                    List<String> warnings = get();
                    warnings.forEach(warning -> log.append("! " + warning + "\n"));
                    succeeded(installing, isServer, folder, minecraft, warnings);
                } catch (ExecutionException e) {
                    Throwable cause = e.getCause();
                    String message = cause instanceof InstallerException ? cause.getMessage() : cause.toString();
                    log.append("Error: " + message + "\n");
                    DesktopNotification.show(
                            "PolyLoader " + payload.polyVersion(),
                            text(installing ? "notifyFailed" : "notifyRemoveFailed"),
                            true,
                            () -> {},
                            () -> {});
                    JOptionPane.showMessageDialog(frame, message, text("failed"), JOptionPane.ERROR_MESSAGE);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    /** The typed size of a memory box, or "" when it shows the default entry. */
    private String size(JComboBox<String> box, String defaultKey) {
        Object value = box.getEditor().getItem();
        String typed = value == null ? "" : value.toString().strip();
        return typed.equals(text(defaultKey)) ? "" : typed;
    }

    /**
     * Notifies the player and closes the installer, unless they unticked "close" or there are warnings to read;
     * without a notification area the old dialog shows instead.
     */
    private void succeeded(boolean installing, boolean isServer, Path folder, String minecraft, List<String> warnings) {
        boolean close = closeWhenDone.isSelected() && warnings.isEmpty();
        String message;
        Runnable onClick;
        if (isServer) {
            message = text("notifyServerInstalled").formatted(minecraft);
            onClick = () -> openFolder(folder);
        } else if (installing) {
            message = text("notifyInstalled").formatted(minecraft, minecraft);
            onClick = () -> openMods(folder);
        } else {
            message = text("notifyRemoved").formatted(minecraft);
            onClick = () -> {};
        }
        boolean notified = DesktopNotification.show(
                "PolyLoader " + payload.polyVersion(),
                message,
                false,
                onClick,
                close ? InstallerWindow::exit : () -> {});
        if (close) {
            frame.setVisible(false);
        }
        if (!notified || !warnings.isEmpty()) {
            if (isServer) {
                finishedServer(folder, minecraft, warnings);
            } else if (installing) {
                finished(folder, minecraft, warnings);
            } else {
                JOptionPane.showMessageDialog(frame, text("removed").formatted(minecraft));
            }
            if (close) {
                exit();
            }
        }
    }

    private static void exit() {
        System.exit(0);
    }

    private void openMods(Path folder) {
        openFolder(folder.resolve("mods"));
    }

    private void openFolder(Path folder) {
        if (Files.isDirectory(folder) && Desktop.isDesktopSupported()) {
            try {
                Desktop.getDesktop().open(folder.toFile());
            } catch (IOException | UnsupportedOperationException e) {
                log.append("Could not open " + folder + ": " + e.getMessage() + "\n");
            }
        }
    }

    private void finishedServer(Path folder, String minecraft, List<String> warnings) {
        String message = text("serverInstalled").formatted(payload.polyVersion(), minecraft, folder);
        if (!warnings.isEmpty()) {
            message += "\n\n" + String.join("\n", warnings);
        }
        Object[] options = {text("openFolder"), text("close")};
        int choice = JOptionPane.showOptionDialog(
                frame,
                message,
                "PolyLoader",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                options,
                options[1]);
        if (choice == 0) {
            openFolder(folder);
        }
    }

    private void finished(Path folder, String minecraft, List<String> warnings) {
        String message = text("installed").formatted(payload.polyVersion(), minecraft, minecraft);
        if (!warnings.isEmpty()) {
            message += "\n\n" + String.join("\n", warnings);
        }
        Object[] options = {text("openMods"), text("close")};
        int choice = JOptionPane.showOptionDialog(
                frame,
                message,
                "PolyLoader",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.INFORMATION_MESSAGE,
                null,
                options,
                options[1]);
        if (choice == 0) {
            openMods(folder);
        }
    }

    private void setBusy(boolean busy) {
        install.setEnabled(!busy);
        uninstall.setEnabled(!busy);
    }

    private static final Map<String, String> ENGLISH = Map.ofEntries(
            Map.entry("title", "PolyLoader %s installer"),
            Map.entry("target", "Install for"),
            Map.entry("client", "Client"),
            Map.entry("server", "Server"),
            Map.entry("serverDirectory", "Server folder"),
            Map.entry(
                    "notifyServerInstalled",
                    "Server for Minecraft %s installed. Start it with run.bat or run.sh. Click to open the folder."),
            Map.entry(
                    "serverInstalled",
                    "PolyLoader %s server for Minecraft %s is installed in\n%s\n\nStart it with run.bat (Windows) or"
                            + " run.sh, or java -jar polyloader-server.jar nogui. It needs Java 25 or newer.\nThe first"
                            + " start stops at Minecraft's EULA: read it and set eula=true in eula.txt.\nPut mods into"
                            + " the mods folder."),
            Map.entry("openFolder", "Open folder"),
            Map.entry("minecraft", "Minecraft version"),
            Map.entry("directory", "Launcher folder"),
            Map.entry("browse", "Browse…"),
            Map.entry("profile", "Create a launcher profile"),
            Map.entry("maxMemory", "Memory (-Xmx)"),
            Map.entry("minMemory", "Starting memory (-Xms)"),
            Map.entry("launcherDefault", "Launcher default"),
            Map.entry("notSet", "Not set"),
            Map.entry("pcMemory", "This PC has %d GB"),
            Map.entry("memoryHint", "For example 4G"),
            Map.entry("badMemory", "Check the memory"),
            Map.entry("closeWhenDone", "Close the installer when done"),
            Map.entry("advancedShow", "Advanced ▸"),
            Map.entry("advancedHide", "Advanced ▾"),
            Map.entry(
                    "notifyInstalled",
                    "Installed for Minecraft %s. Choose the profile \"PolyLoader %s\" in the Minecraft Launcher."
                            + " Click to open the mods folder."),
            Map.entry("notifyRemoved", "Removed from Minecraft %s."),
            Map.entry("notifyFailed", "Installation failed. The installer window says why."),
            Map.entry("notifyRemoveFailed", "Uninstall failed. The installer window says why."),
            Map.entry("install", "Install"),
            Map.entry("uninstall", "Uninstall"),
            Map.entry(
                    "launcherRunning",
                    "The Minecraft Launcher is running. Close it first, or it may drop the new"
                            + " profile when it exits.\nInstall anyway?"),
            Map.entry(
                    "installed",
                    "PolyLoader %s for Minecraft %s is installed.\n\nIn the Minecraft Launcher, choose"
                            + " the profile \"PolyLoader %s\" and press Play.\nPut Poly Mods (and supported Fabric mods) into"
                            + " the mods folder."),
            Map.entry("removed", "PolyLoader for Minecraft %s is removed. The mods folder was left as it is."),
            Map.entry("failed", "Installation failed"),
            Map.entry("openMods", "Open mods folder"),
            Map.entry("close", "Close"));

    private static final Map<String, String> KOREAN = Map.ofEntries(
            Map.entry("title", "PolyLoader %s 설치"),
            Map.entry("target", "설치 대상"),
            Map.entry("client", "클라이언트"),
            Map.entry("server", "서버"),
            Map.entry("serverDirectory", "서버 폴더"),
            Map.entry("notifyServerInstalled", "Minecraft %s 서버를 설치했습니다. run.bat 또는 run.sh로 시작하세요. 누르면 폴더가 열립니다."),
            Map.entry(
                    "serverInstalled",
                    "Minecraft %2$s용 PolyLoader %1$s 서버를 설치했습니다.\n%3$s\n\nrun.bat(Windows)이나 run.sh, 또는"
                            + " java -jar polyloader-server.jar nogui로 시작합니다. Java 25 이상이 필요합니다.\n처음 시작하면"
                            + " Minecraft EULA 확인에서 멈춥니다. EULA를 읽고 eula.txt에 eula=true로 적으세요.\n모드는 mods"
                            + " 폴더에 넣습니다."),
            Map.entry("openFolder", "폴더 열기"),
            Map.entry("minecraft", "Minecraft 버전"),
            Map.entry("directory", "런처 폴더"),
            Map.entry("browse", "찾아보기…"),
            Map.entry("profile", "런처 프로필 만들기"),
            Map.entry("maxMemory", "메모리 (-Xmx)"),
            Map.entry("minMemory", "시작 메모리 (-Xms)"),
            Map.entry("launcherDefault", "런처 기본값"),
            Map.entry("notSet", "지정 안 함"),
            Map.entry("pcMemory", "이 PC의 메모리: %d GB"),
            Map.entry("memoryHint", "예: 4G"),
            Map.entry("badMemory", "메모리 값을 확인하세요"),
            Map.entry("closeWhenDone", "완료되면 설치 프로그램 닫기"),
            Map.entry("advancedShow", "고급 설정 ▸"),
            Map.entry("advancedHide", "고급 설정 ▾"),
            Map.entry(
                    "notifyInstalled",
                    "Minecraft %s용으로 설치했습니다. Minecraft Launcher에서 \"PolyLoader %s\" 프로필을 고르세요."
                            + " 누르면 mods 폴더가 열립니다."),
            Map.entry("notifyRemoved", "Minecraft %s에서 제거했습니다."),
            Map.entry("notifyFailed", "설치하지 못했습니다. 이유는 설치 프로그램 창에 있습니다."),
            Map.entry("notifyRemoveFailed", "제거하지 못했습니다. 이유는 설치 프로그램 창에 있습니다."),
            Map.entry("install", "설치"),
            Map.entry("uninstall", "제거"),
            Map.entry(
                    "launcherRunning",
                    "Minecraft Launcher가 실행 중입니다. 런처가 꺼질 때 새 프로필을 지울 수 있으니" + " 먼저 닫아 주세요.\n그래도 설치할까요?"),
            Map.entry(
                    "installed",
                    "Minecraft %2$s용 PolyLoader %1$s를 설치했습니다.\n\nMinecraft Launcher에서"
                            + " \"PolyLoader %3$s\" 프로필을 고르고 플레이를 누르세요.\nPoly 모드(와 지원되는 Fabric 모드)는"
                            + " mods 폴더에 넣습니다."),
            Map.entry("removed", "Minecraft %s용 PolyLoader를 제거했습니다. mods 폴더는 그대로 두었습니다."),
            Map.entry("failed", "설치하지 못했습니다"),
            Map.entry("openMods", "mods 폴더 열기"),
            Map.entry("close", "닫기"));
}
