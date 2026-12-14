//    @WrapOperation(
//        method = "addAdvancement",
//        at = @At(
//            value = "NEW",
//            target = "(Lnet/minecraft/client/gui/screen/advancement/AdvancementTab;Lnet/minecraft/client/MinecraftClient;Lnet/minecraft/advancement/PlacedAdvancement;Lnet/minecraft/advancement/AdvancementDisplay;)Lnet/minecraft/client/gui/screen/advancement/AdvancementWidget;"
//        )
//    )
//    public AdvancementWidget restructureAbilitiesAdvancements(
//        AdvancementTab tab,
//        MinecraftClient client,
//        @NotNull PlacedAdvancement advancement,
//        AdvancementDisplay display,
//        @NotNull Operation<AdvancementWidget> original
//    ) {
//        AbilityType abilityTypeToAdd = null;
//        boolean isFirstInRow = false;
//        boolean shouldSkipVanillaBehavior = false;
//        if (AdvancementsTabType.findByAdvancement(root) == AdvancementsTabType.ABILITIES) {
//            abilityTypeToAdd = AbilityType.findByAdvancement(advancement);
//            if (abilityTypeToAdd != null) {
//                List<List<AbilityType>> rows = AchieveToDoClient.getAbilityRows();
//                if (rows != null) {
//                    for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
//                        List<AbilityType> row = rows.get(rowIndex);
//                        if (abilityTypeToAdd == row.getFirst()) {
//                            isFirstInRow = true;
//                            display.setPos(display.getX(), rowIndex);
//                            break;
//                        }
//                    }
//                    if (!isFirstInRow) {
//                        for (int rowIndex = 0; rowIndex < rows.size(); rowIndex++) {
//                            List<AbilityType> row = rows.get(rowIndex);
//                            int columnIndex = row.indexOf(abilityTypeToAdd);
//                            if (columnIndex != -1) {
//                                display.setPos(columnIndex + 1, rowIndex);
//                                break;
//                            }
//                        }
//                        shouldSkipVanillaBehavior = true;
//                    }
//                }
//            }
//        }
//        AdvancementWidget advancementWidget = original.call(tab, client, advancement, display);
//        if (abilityTypeToAdd != null) {
//            if (isFirstInRow || shouldSkipVanillaBehavior) {
//                pendingAbilityWidgets.put(abilityTypeToAdd, advancementWidget);
//            }
//            if (pendingAbilityWidgets.size() == AbilityType.values().length) {
//                List<List<AbilityType>> rows = AchieveToDoClient.getAbilityRows();
//
//                for (List<AbilityType> row : rows) {
//                    for (int columnIndex = 1; columnIndex < row.size(); columnIndex++) {
//                        AbilityType abilityType = row.get(columnIndex);
//                        AbilityType previousAbilityType = row.get(columnIndex - 1);
//                        AdvancementWidget currentWidget = pendingAbilityWidgets.get(abilityType);
//                        if (currentWidget == null) {
//                            for (AdvancementEntry widgetAdvancement : widgets.keySet()) {
//                                if (AbilityType.findByAdvancement(widgetAdvancement) == abilityType) {
//                                    currentWidget = widgets.get(widgetAdvancement);
//                                }
//                            }
//                        }
//                        if (currentWidget == null) {
//                            continue;
//                        }
//                        AdvancementWidget parentWidget = pendingAbilityWidgets.get(previousAbilityType);
//                        if (parentWidget == null) {
//                            for (AdvancementEntry widgetAdvancement : widgets.keySet()) {
//                                if (AbilityType.findByAdvancement(widgetAdvancement) == previousAbilityType) {
//                                    parentWidget = widgets.get(widgetAdvancement);
//                                }
//                            }
//                        }
//                        if (parentWidget == null) {
//                            continue;
//                        }
//                        currentWidget.parent = parentWidget;
//                        parentWidget.addChild(currentWidget);
//                        addWidget(currentWidget, currentWidget.advancement.getAdvancementEntry());
//                    }
//                }
//            }
//        }
//        return shouldSkipVanillaBehavior ? null : advancementWidget;
//    }
