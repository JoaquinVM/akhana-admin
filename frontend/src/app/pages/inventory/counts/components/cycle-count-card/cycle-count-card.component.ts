import { Component, computed, input, output } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ABC_FREQUENCY, CycleCountPlan, overdueText } from '../../../../../core/inventory/models/replenishment.models';

/**
 * INV-17: what to count today, by the ABC of the profit, and the accuracy of the counts. The list does not change during
 * the day: what is counted stays, marked. «Contar estos» starts the cyclic count of what is left, or opens the one
 * already open.
 */
@Component({
  selector: 'app-cycle-count-card',
  standalone: true,
  imports: [CommonModule],
  templateUrl: './cycle-count-card.component.html',
  styleUrls: ['./cycle-count-card.component.css']
})
export class CycleCountCardComponent {
  readonly plan = input.required<CycleCountPlan>();
  readonly isCreating = input<boolean>(false);
  readonly start = output<void>();
  readonly openCount = output<string>();

  readonly frequency = ABC_FREQUENCY;
  readonly overdueText = overdueText;

  readonly counted = computed(() => this.plan().items.filter(i => i.countedToday).length);
  readonly waitingTomorrow = computed(() => Math.max(0, this.plan().due - this.plan().items.length));
}
