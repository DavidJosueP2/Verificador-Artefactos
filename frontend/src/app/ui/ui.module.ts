import { ClipboardModule } from '@angular/cdk/clipboard';
import { DialogModule } from '@angular/cdk/dialog';
import { CdkListboxModule } from '@angular/cdk/listbox';
import { CdkMenuModule } from '@angular/cdk/menu';
import { OverlayModule } from '@angular/cdk/overlay';
import { NgModule } from '@angular/core';
import { MatTooltipModule } from '@angular/material/tooltip';
import { UiCommand, UiNavigationMenu, UiToggleGroup } from './actions';
import { UiDataTable, UiPagination } from './collections';
import { UiClearFilters } from './clear-filters.component';
import { UiAccordion, UiDirection, UiTab, UiTabs } from './disclosure';
import { UiCalendar, UiCombobox, UiDatePicker, UiDateRangePicker, UiInputOtp, UiSelect, UiSlider, UiToggle } from './forms';
import { UiQuestion, UiQuestionnaire, UiResizable, UiSidebar } from './layout';
import { UiAvatar, UiCarousel, UiChart, UiCodeBlock, UiMessageScroller, UiProgress, UiSocialFeedback } from './media';
import { UiDialogPanel, UiDialogTrigger, UiPopover } from './overlays';
import { UiBadge, UiButton, UiInput, UiSwitch } from './primitives';
import { UiToaster } from './toast';

const components = [
  ClipboardModule, DialogModule, CdkListboxModule, CdkMenuModule, OverlayModule, MatTooltipModule,
  UiCommand, UiNavigationMenu, UiToggleGroup,
  UiDataTable, UiPagination, UiClearFilters, UiAccordion, UiDirection, UiTab, UiTabs,
  UiCalendar, UiCombobox, UiDatePicker, UiDateRangePicker, UiInputOtp, UiSelect, UiSlider, UiToggle, UiQuestion, UiQuestionnaire,
  UiResizable, UiSidebar, UiAvatar, UiCarousel, UiChart, UiCodeBlock, UiMessageScroller, UiProgress,
  UiSocialFeedback, UiDialogPanel, UiDialogTrigger, UiPopover, UiBadge, UiButton, UiInput, UiSwitch, UiToaster,
];

@NgModule({ imports: components, exports: components })
export class UiModule {}
