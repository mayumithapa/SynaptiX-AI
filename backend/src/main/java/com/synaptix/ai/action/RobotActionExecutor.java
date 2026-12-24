package com.synaptix.ai.action;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.awt.*;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;

/**
 * Translates an Action into native desktop operations via java.awt.Robot.
 *
 * All methods called here are blocking, platform-synchronous and NOT thread-safe
 * (a Robot held by the OS input queue). The caller MUST serialise calls — see
 * ConcurrencyConfig#executionExecutor (single-threaded).
 */
@Component
public class RobotActionExecutor {

    private static final Logger log = LoggerFactory.getLogger(RobotActionExecutor.class);
    private final Robot robot;
    private final Dimension screen;

    public RobotActionExecutor() throws AWTException {
        this.robot = new Robot();
        this.robot.setAutoWaitForIdle(true);
        this.screen = Toolkit.getDefaultToolkit().getScreenSize();
    }

    public int screenWidth()  { return (int) screen.getWidth(); }
    public int screenHeight() { return (int) screen.getHeight(); }

    public ActionResult execute(Action a) {
        long start = System.nanoTime();
        try {
            switch (a.type()) {
                case CLICK -> {
                    int x = a.intParam("x", -1), y = a.intParam("y", -1);
                    robot.mouseMove(x, y);
                    robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
                    robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
                }
                case DOUBLE_CLICK -> {
                    int x = a.intParam("x", -1), y = a.intParam("y", -1);
                    robot.mouseMove(x, y);
                    for (int i = 0; i < 2; i++) {
                        robot.mousePress(InputEvent.BUTTON1_DOWN_MASK);
                        robot.mouseRelease(InputEvent.BUTTON1_DOWN_MASK);
                    }
                }
                case RIGHT_CLICK -> {
                    robot.mouseMove(a.intParam("x", -1), a.intParam("y", -1));
                    robot.mousePress(InputEvent.BUTTON3_DOWN_MASK);
                    robot.mouseRelease(InputEvent.BUTTON3_DOWN_MASK);
                }
                case MOVE_MOUSE -> robot.mouseMove(a.intParam("x", -1), a.intParam("y", -1));
                case TYPE_TEXT -> typeText(a.stringParam("text", ""));
                case PRESS_KEY -> pressKey(a.stringParam("key", ""));
                case KEY_COMBINATION -> keyCombo(a.stringParam("keys", ""));
                case SCROLL -> robot.mouseWheel(a.intParam("amount", 0));
                case WAIT -> Thread.sleep(Math.max(0, a.intParam("ms", 100)));
                case TASK_COMPLETE, REQUEST_CONFIRMATION -> {
                    /* no desktop effect — handled at the agent layer */
                }
            }
            return ActionResult.ok(a, (System.nanoTime() - start) / 1_000_000);
        } catch (Exception e) {
            log.warn("action failed: {}", a.actionId(), e);
            return ActionResult.failed(a, e.getMessage(), (System.nanoTime() - start) / 1_000_000);
        }
    }

    private void typeText(String text) {
        for (char c : text.toCharArray()) {
            int code = KeyEvent.getExtendedKeyCodeForChar(c);
            boolean shift = Character.isUpperCase(c);
            if (shift) robot.keyPress(KeyEvent.VK_SHIFT);
            robot.keyPress(code);
            robot.keyRelease(code);
            if (shift) robot.keyRelease(KeyEvent.VK_SHIFT);
        }
    }

    private void pressKey(String name) {
        Integer code = keyCode(name);
        if (code == null) { log.warn("unknown key: {}", name); return; }
        robot.keyPress(code);
        robot.keyRelease(code);
    }

    private void keyCombo(String spec) {
        String[] keys = spec.split("\\+");
        var codes = new java.util.ArrayList<Integer>();
        for (String k : keys) {
            Integer c = keyCode(k.trim());
            if (c == null) { log.warn("unknown key in combo: {}", k); return; }
            codes.add(c);
        }
        for (int c : codes) robot.keyPress(c);
        for (int i = codes.size() - 1; i >= 0; i--) robot.keyRelease(codes.get(i));
    }

    private static Integer keyCode(String name) {
        return switch (name.toUpperCase()) {
            case "ENTER", "RETURN" -> KeyEvent.VK_ENTER;
            case "TAB" -> KeyEvent.VK_TAB;
            case "ESC", "ESCAPE" -> KeyEvent.VK_ESCAPE;
            case "SPACE" -> KeyEvent.VK_SPACE;
            case "BACKSPACE" -> KeyEvent.VK_BACK_SPACE;
            case "DELETE" -> KeyEvent.VK_DELETE;
            case "CTRL", "CONTROL" -> KeyEvent.VK_CONTROL;
            case "SHIFT" -> KeyEvent.VK_SHIFT;
            case "ALT" -> KeyEvent.VK_ALT;
            case "META", "CMD", "WIN" -> KeyEvent.VK_WINDOWS;
            case "UP" -> KeyEvent.VK_UP;
            case "DOWN" -> KeyEvent.VK_DOWN;
            case "LEFT" -> KeyEvent.VK_LEFT;
            case "RIGHT" -> KeyEvent.VK_RIGHT;
            default -> {
                if (name.length() == 1) yield KeyEvent.getExtendedKeyCodeForChar(name.charAt(0));
                yield null;
            }
        };
    }
}
