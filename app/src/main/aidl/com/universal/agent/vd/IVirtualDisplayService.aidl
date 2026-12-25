package com.universal.agent.vd;

interface IVirtualDisplayService {
    void destroy();
    int createDisplay(int width, int height, int dpi);
    void destroyDisplay();
    int getDisplayId();
    boolean launchApp(String packageName);
    boolean tap(int x, int y);
    boolean swipe(int x1, int y1, int x2, int y2, int durationMs);
    boolean inputText(String text);
    boolean keyEvent(int keyCode);
    byte[] capturePng();
}
