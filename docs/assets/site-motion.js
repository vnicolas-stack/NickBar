(() => {
  const root = document.documentElement;
  const prefersStill = matchMedia('(prefers-reduced-motion: reduce)');
  const hoverCapable = matchMedia('(hover: hover)');
  const shouldReduce = () => prefersStill.matches || root.classList.contains('site-motion-paused');

  try {
    root.classList.toggle('site-motion-paused', localStorage.getItem('nickbar-motion') === 'paused');
  } catch {}

  const reveals = document.querySelectorAll('[data-reveal]');
  if (reveals.length && 'IntersectionObserver' in window) {
    const activeReveals = new Set();
    const observer = new IntersectionObserver(entries => {
      entries.forEach(({ target, isIntersecting }) => {
        if (!isIntersecting) return;
        observer.unobserve(target);
        if (shouldReduce() || !target.animate) return;
        const animation = target.animate(
          [{ opacity: .28, transform: 'translateY(18px)' }, { opacity: 1, transform: 'translateY(0)' }],
          { duration: 550, easing: 'cubic-bezier(.22,.72,.25,1)' },
        );
        activeReveals.add(animation);
        animation.finished.then(
          () => activeReveals.delete(animation),
          () => activeReveals.delete(animation),
        );
      });
    }, { threshold: .06 });
    reveals.forEach(element => observer.observe(element));

    function stopRevealsIfNeeded() {
      if (shouldReduce()) activeReveals.forEach(animation => animation.cancel());
    }
    prefersStill.addEventListener('change', stopRevealsIfNeeded);
    document.addEventListener('nickbar-motion-change', stopRevealsIfNeeded);
  }

  const gallery = document.querySelector('.showcase');
  if (!gallery) return;

  const viewport = gallery.querySelector('.showcase-viewport');
  const track = viewport.querySelector('.showcase-track');
  const slides = Array.from(track.querySelectorAll('.showcase-slide'));
  if (slides.length < 2) return;

  const caption = gallery.querySelector('[data-current-caption]');
  const title = caption.querySelector('[data-slide-title]');
  const description = caption.querySelector('[data-slide-description]');
  const controls = gallery.querySelector('.showcase-controls');
  const rotation = controls.querySelector('.showcase-rotation');
  const steps = controls.querySelector('.showcase-steps');
  const viewer = gallery.querySelector('.showcase-dialog');
  const viewerTitle = viewer?.querySelector('#showcase-dialog-title');
  const viewerImage = viewer?.querySelector('.showcase-dialog-media img');
  const labels = slides.map(slide => ({
    title: slide.querySelector('figcaption strong').textContent,
    description: slide.querySelector('figcaption p').textContent,
  }));

  if (viewer && typeof viewer.showModal === 'function') {
    slides.forEach((slide, index) => {
      const link = slide.querySelector('.showcase-media');
      link.setAttribute('aria-haspopup', 'dialog');
      link.addEventListener('click', event => {
        if (event.button !== 0 || event.ctrlKey || event.altKey || event.metaKey || event.shiftKey) return;
        event.preventDefault();
        viewerTitle.textContent = labels[index].title;
        viewerImage.src = link.href;
        viewerImage.alt = link.querySelector('img').alt;
        stopAutoplay();
        viewer.showModal();
      });
    });
    viewer.addEventListener('click', event => {
      if (event.target === viewer) viewer.close();
    });
    viewer.addEventListener('close', scheduleAutoplay);
  }

  function cloneSlide(slide) {
    const clone = slide.cloneNode(true);
    clone.setAttribute('aria-hidden', 'true');
    clone.inert = true;
    return clone;
  }

  track.prepend(cloneSlide(slides.at(-1)));
  track.append(cloneSlide(slides[0]));
  const physicalSlides = Array.from(track.children);

  const dwell = 4700;
  const settleDelay = 180;
  let current = 0;
  let inView = !('IntersectionObserver' in window);
  let hovering = false;
  let userPaused = false;
  let pointerDown = false;
  let scrolling = false;
  let autoplayTimer = 0;
  let settleTimer = 0;
  let captionAnimation;

  const dots = labels.map(({ title: label }, index) => {
    const button = document.createElement('button');
    button.type = 'button';
    button.setAttribute('aria-label', `Ir para ${label}`);
    button.addEventListener('click', () => moveTo(index + 1));
    steps.append(button);
    return button;
  });

  gallery.classList.add('is-enhanced');
  gallery.setAttribute('aria-roledescription', 'carrossel');
  viewport.tabIndex = 0;
  viewport.setAttribute('role', 'group');
  viewport.setAttribute('aria-label', 'Capturas de tela. Use as setas para navegar.');
  caption.hidden = false;
  controls.hidden = false;

  function stopAutoplay() {
    clearTimeout(autoplayTimer);
    autoplayTimer = 0;
  }

  function scheduleAutoplay() {
    stopAutoplay();
    if (viewer?.open || shouldReduce() || userPaused || hovering || pointerDown || scrolling || !inView || document.hidden) return;
    autoplayTimer = setTimeout(() => moveTo(current + 2), dwell);
  }

  function leftFor(physicalIndex) {
    const bounds = physicalSlides[physicalIndex].getBoundingClientRect();
    const viewportBounds = viewport.getBoundingClientRect();
    const delta = bounds.left + bounds.width / 2 - viewportBounds.left - viewport.clientWidth / 2;
    return viewport.scrollLeft + delta;
  }

  function closestSlide() {
    let closest = 0;
    for (let index = 1; index < physicalSlides.length; index += 1) {
      if (Math.abs(leftFor(index) - viewport.scrollLeft) < Math.abs(leftFor(closest) - viewport.scrollLeft)) {
        closest = index;
      }
    }
    return closest;
  }

  function scrollTo(physicalIndex, smooth) {
    viewport.scrollTo({ left: leftFor(physicalIndex), behavior: smooth && !shouldReduce() ? 'smooth' : 'instant' });
  }

  function showSlide(index) {
    const changed = index !== current;
    current = index;
    const copy = labels[index];
    caption.setAttribute('aria-live', userPaused || shouldReduce() ? 'polite' : 'off');
    title.textContent = copy.title;
    description.textContent = copy.description;
    physicalSlides.forEach((slide, position) => {
      slide.classList.toggle('is-current', position === index + 1);
    });
    dots.forEach((dot, position) => {
      if (position === index) dot.setAttribute('aria-current', 'true');
      else dot.removeAttribute('aria-current');
    });

    if (!changed || shouldReduce() || !caption.animate) return;
    captionAnimation?.cancel();
    captionAnimation = caption.animate(
      [{ opacity: .25, transform: 'translateY(7px)' }, { opacity: 1, transform: 'translateY(0)' }],
      { duration: 320, easing: 'ease-out' },
    );
  }

  function finishScroll() {
    clearTimeout(settleTimer);
    if (pointerDown) return;
    let physicalIndex = closestSlide();
    if (physicalIndex === 0) {
      physicalIndex = slides.length;
      scrollTo(physicalIndex, false);
    } else if (physicalIndex === physicalSlides.length - 1) {
      physicalIndex = 1;
      scrollTo(physicalIndex, false);
    }
    showSlide(physicalIndex - 1);
    scrolling = false;
    scheduleAutoplay();
  }

  function deferSettle() {
    clearTimeout(settleTimer);
    settleTimer = setTimeout(finishScroll, settleDelay);
  }

  function moveTo(physicalIndex) {
    stopAutoplay();
    scrolling = true;
    scrollTo(Math.min(physicalSlides.length - 1, Math.max(0, physicalIndex)), true);
    deferSettle();
  }

  function updatePauseButton() {
    rotation.disabled = shouldReduce();
    rotation.textContent = rotation.disabled ? 'Avanço automático desligado'
      : userPaused ? 'Retomar carrossel' : 'Pausar carrossel';
    caption.setAttribute('aria-live', userPaused || shouldReduce() ? 'polite' : 'off');
    if (shouldReduce()) {
      captionAnimation?.cancel();
      if (scrolling && !pointerDown) {
        scrollTo(closestSlide(), false);
        finishScroll();
      }
    }
    scheduleAutoplay();
  }

  viewport.addEventListener('scroll', () => {
    scrolling = true;
    stopAutoplay();
    deferSettle();
  }, { passive: true });
  viewport.addEventListener('scrollend', finishScroll);
  viewport.addEventListener('pointerenter', () => {
    if (!hoverCapable.matches) return;
    hovering = true;
    stopAutoplay();
  });
  viewport.addEventListener('pointerleave', () => {
    hovering = false;
    scheduleAutoplay();
  });
  viewport.addEventListener('pointerdown', () => {
    pointerDown = true;
    stopAutoplay();
  }, { passive: true });
  function releasePointer() {
    if (!pointerDown) return;
    pointerDown = false;
    deferSettle();
  }
  window.addEventListener('pointerup', releasePointer);
  window.addEventListener('pointercancel', releasePointer);
  gallery.addEventListener('focusin', event => {
    if (gallery.contains(event.relatedTarget) || !event.target.matches(':focus-visible')) return;
    userPaused = true;
    updatePauseButton();
  });
  controls.querySelector('[data-showcase-prev]').addEventListener('click', () => moveTo(closestSlide() - 1));
  controls.querySelector('[data-showcase-next]').addEventListener('click', () => moveTo(closestSlide() + 1));
  rotation.addEventListener('click', () => {
    userPaused = !userPaused;
    updatePauseButton();
  });
  viewport.addEventListener('keydown', event => {
    if (!['ArrowLeft', 'ArrowRight'].includes(event.key)) return;
    event.preventDefault();
    moveTo(closestSlide() + (event.key === 'ArrowLeft' ? -1 : 1));
  });
  if ('IntersectionObserver' in window) {
    const observer = new IntersectionObserver(([entry]) => {
      inView = entry.isIntersecting;
      scheduleAutoplay();
    }, { threshold: .18 });
    observer.observe(viewport);
  }

  let previousWidth = viewport.clientWidth;
  function realign() {
    if (viewport.clientWidth === previousWidth) return;
    previousWidth = viewport.clientWidth;
    scrollTo(current + 1, false);
    deferSettle();
  }
  if ('ResizeObserver' in window) new ResizeObserver(realign).observe(viewport);
  else window.addEventListener('resize', realign);
  prefersStill.addEventListener('change', updatePauseButton);
  document.addEventListener('nickbar-motion-change', updatePauseButton);
  document.addEventListener('visibilitychange', scheduleAutoplay);

  scrollTo(1, false);
  showSlide(0);
  updatePauseButton();
})();
