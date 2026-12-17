import { Component, ElementRef, OnDestroy, OnInit, computed, inject, signal, viewChildren } from '@angular/core';
import { PaymentFlowService } from '../payment-flow.service';

/** A-08 · Code de confirmation — /paiement/otp (P1 Hanane). 6 cells, auto-advance, paste, countdown, 3 attempts. */
@Component({
  selector: 'app-terminal-otp',
  standalone: true,
  templateUrl: './terminal-otp.component.html',
  styleUrl: './terminal-otp.component.scss'
})
export class TerminalOtpComponent implements OnInit, OnDestroy {
  protected readonly flow = inject(PaymentFlowService);
  protected readonly cells = [0, 1, 2, 3, 4, 5];
  protected readonly digits = signal<string[]>([]);
  protected readonly left = signal(180);
  private readonly inputs = viewChildren<ElementRef<HTMLInputElement>>('cell');
  private tick?: ReturnType<typeof setInterval>;

  protected readonly countdown = computed(() => {
    const s = this.left();
    return `${Math.floor(s / 60).toString().padStart(2, '0')}:${(s % 60).toString().padStart(2, '0')}`;
  });

  ngOnInit(): void {
    const update = () => this.left.set(Math.max(0, Math.round((this.flow.otpExpiresAt() - Date.now()) / 1000)));
    update();
    this.tick = setInterval(update, 1000);
    setTimeout(() => this.focus(0));
  }

  ngOnDestroy(): void {
    clearInterval(this.tick);
  }

  protected cellValue(i: number): string {
    return this.digits()[i] || '';
  }

  protected onInput(i: number, e: Event): void {
    const el = e.target as HTMLInputElement;
    const d = el.value.replace(/\D/g, '').slice(-1);
    const next = [...this.digits()].slice(0, i);
    if (d) {
      next[i] = d;
    }
    this.digits.set(next.filter((x) => x !== undefined));
    el.value = d;
    if (d) {
      this.focus(i + 1);
    }
  }

  protected onBack(i: number, e: Event): void {
    if (!(e.target as HTMLInputElement).value && i > 0) {
      this.digits.set(this.digits().slice(0, i - 1));
      this.focus(i - 1);
    } else {
      this.digits.set(this.digits().slice(0, i));
    }
  }

  protected onPaste(e: ClipboardEvent): void {
    e.preventDefault();
    const code = (e.clipboardData?.getData('text') ?? '').replace(/\D/g, '').slice(0, 6);
    this.digits.set([...code]);
    this.focus(Math.min(5, code.length));
  }

  protected validate(): void {
    this.flow.submitOtp(this.digits().join(''));
    this.digits.set([]);
    this.focus(0);
  }

  private focus(i: number): void {
    setTimeout(() => this.inputs()[i]?.nativeElement.focus());
  }
}
