/* 启动与遥控器按键分发：方向键移动焦点，Enter 确认，Esc / Backspace 逐级返回。
 * 页面可通过 onKey 优先接管按键（播放器、搜索键盘）。 */
const OK_KEYS = new Set(['Enter', 'NumpadEnter', 'Select']);
const BACK_KEYS = new Set(['Escape', 'Backspace', 'GoBack', 'BrowserBack']);

/** 移动焦点；从侧栏右移时回到内容区上次停留的位置。 */
const moveFocus = (direction) => {
  if (direction === 'right' && Rail.contains(Focus.current())) {
    Router.focusContent();
    return;
  }
  Focus.move(direction);
};

/** @param {KeyboardEvent} event */
const handleKeydown = (event) => {
  if (event.key === 'Tab') {
    event.preventDefault();
    return;
  }
  if (Router.dispatchKey(event)) {
    event.preventDefault();
    return;
  }
  const direction = Focus.DIRECTIONS[event.key];
  if (direction) {
    event.preventDefault();
    moveFocus(direction);
  } else if (OK_KEYS.has(event.key)) {
    event.preventDefault();
    if (!event.repeat) Focus.activate();
  } else if (BACK_KEYS.has(event.key)) {
    event.preventDefault();
    if (!event.repeat) Router.back();
  }
};

/** 鼠标点击时同步焦点，方便在电脑上用鼠标辅助浏览。 */
const handlePointerFocus = (event) => {
  const target = event.target.closest('[data-focus]');
  if (target && Focus.inScope(target) && target !== Focus.current()) Focus.focus(target);
};

/** 挂载侧栏、弹层与提示，启动路由并开始监听遥控器按键。 */
const boot = () => {
  const stage = document.querySelector('.stage');
  const rail = Rail.build();
  stage.prepend(rail);
  Overlay.mount(stage);
  Toast.mount(stage);
  Router.start({ hostElement: stage.querySelector('.screens'), railElement: rail, initialTab: 'home' });
  document.addEventListener('keydown', handleKeydown);
  document.addEventListener('click', handlePointerFocus, true);
};

document.addEventListener('DOMContentLoaded', boot);
