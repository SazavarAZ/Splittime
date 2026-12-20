import SwiftUI
import AudioToolbox
import UIKit

@main
struct FotoFinishApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var ble = BLEManager()
    @StateObject private var results = ResultsStore()
    @StateObject private var session = RaceSession()
    @StateObject private var disk = YandexDisk()
    @StateObject private var parallel = ParallelHeat()
    @StateObject private var roster = RosterStore.shared
    @ObservedObject private var coachLink = CoachSessionLink.shared
    @AppStorage(SettingKey.appearance) private var appearanceRaw = Appearance.dark.rawValue
    private var appearance: Appearance { Appearance(rawValue: appearanceRaw) ?? .dark }
    /// Раз в минуту — проверка «2 часа без заездов». Один таймер на всё время работы: созданный в `body`, он
    /// пересоздавался при каждом обновлении экрана (заряд моста раз в минуту) и мог не сработать ни разу
    /// (проверка 09.12.2026).
    private let idleTick = Timer.publish(every: 60, on: .main, in: .common).autoconnect()

    init() {
        CrashReporting.start()
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(ble)
                .environmentObject(results)
                .environmentObject(session)
                .environmentObject(disk)
                .environmentObject(parallel)
                .environmentObject(roster)
                .preferredColorScheme(appearance.colorScheme)
                // «Как в системе» после явной темы SwiftUI сам не возвращает — задаём окнам напрямую.
                .onAppear { Appearance.apply(appearance) }
                .onChange(of: appearanceRaw) { raw in Appearance.apply(Appearance(rawValue: raw) ?? .dark) }
                .tint(Theme.accent)
                .onAppear(perform: wireResults)
                // Пока приложение на экране, iPhone и iPad не засыпают — есть связь или нет.
                .onAppear { UIApplication.shared.isIdleTimerDisabled = true }
                // Приложение вернули на экран — раз в день делается страховочная копия результатов.
                .onReceive(NotificationCenter.default.publisher(for: UIApplication.didBecomeActiveNotification)) { _ in
                    UIApplication.shared.isIdleTimerDisabled = true
                    results.backupIfNeeded()
                    roster.backupIfNeeded()
                    // Телефон спал: мост ещё не на связи и журнал не пришёл. Решать «2 часа без заездов» — через
                    // 30 с, иначе тренировка на эти секунды показана законченной, и «Начать» в них делило её
                    // навсегда (проверка 09.12.2026).
                    IdleTraining.graceUntil = Date().addingTimeInterval(IdleTraining.resumeGrace)
                    // Пауза уже поставлена — проверка через 31 с не ставит новую (иначе ждали 1–2 мин).
                    IdleTraining.lastCheck = Date()
                    DispatchQueue.main.asyncAfter(deadline: .now() + IdleTraining.resumeGrace + 1) { endIdleTraining() }
                }
                // Пришли результаты (журнал моста после связи) или кто-то стартовал — тренировка, закончившаяся сама,
                // продолжается сразу, а не на следующей ежеминутной проверке.
                // После записи: издатель сообщает об изменении до того, как значение записано (проверка 09.12.2026).
                .onReceive(results.$items) { _ in DispatchQueue.main.async { reopenIfContinued() } }
                .onReceive(session.$onCourse) { _ in DispatchQueue.main.async { noteCourseStarts(); reopenIfContinued() } }
                // Раз в минуту: тренировка без стартов и финишей 2 часа заканчивается сама (09.12.2026).
                .onReceive(idleTick) { _ in endIdleTraining() }
                // QR общей сессии, отсканированный камерой iPhone: fotofinish://coach?…
                .onOpenURL { CoachSessionLink.shared.handle($0) }
                .sheet(item: $coachLink.pending) { p in
                    CoachSessionWatchView(urls: p.urls)
                        .environmentObject(results)
                }
        }
    }

    /// Тренировка закончится сама, если 2 часа не было ни стартов, ни финишей (предложение Алексея 09.12.2026).
    /// Не в роли «Я смотрю» и не во время соревнования (его заканчивают в его карточке). Конец — последний заезд
    /// перед перерывом. Финиши пришли поздно (журнал моста после связи), а по времени они в пределах 2 часов от
    /// конца — тренировка сама продолжается, а не делится (вместо ожидания журнала, проверка 09.12.2026).
    private func endIdleTraining(now: Date = Date()) {
        let starts = session.onCourse.map(\.startedAt) + [parallel.realHeatStart].compactMap { $0 }
        let allowed = !SessionRole.isWatching && CompetitionStore.shared.active == nil
        // Демо-старты тренировку не продолжают (проверка 09.12.2026: она то продолжалась, то кончалась каждую минуту).
        if allowed { results.reopenIfContinued(starts: ble.demoMode ? [] : starts, now: now) }
        // Проверки долго не было (телефон спал, таймер стоял) — сначала пауза: связь и журнал (проверка 09.12.2026).
        if now.timeIntervalSince(IdleTraining.lastCheck) > 90 { IdleTraining.graceUntil = now.addingTimeInterval(IdleTraining.resumeGrace) }
        IdleTraining.lastCheck = now
        guard results.isTrainingActive, now >= IdleTraining.graceUntil else { return }
        // Демо-режим при настоящей тренировке: старты демо-«спортсменов» её не продлевают. Тренировка из одного демо
        // держится демо-стартами, но отметку «шла до…» они не поднимают — иначе демо потом продлевало бы настоящую.
        // Без демо старты поднимают отметку и до первого результата (проверка 09.12.2026: датчик не работал, всех
        // убрали с трассы — тренировка кончалась в момент начала).
        // Демо-результаты при выключенном демо тренировку не держат вовсе (проверка 10.12.2026: они поднимали отметку
        // и потом продлевали настоящую).
        let realItems = results.currentItems.filter { !$0.isDemo && $0.imported != true }
        let demoOnly = ble.demoMode && realItems.isEmpty
        let activities = (demoOnly ? ResultsStore.ownActivityDates(results.currentItems) + starts
                                   : ResultsStore.activityDates(realItems) + (ble.demoMode ? [] : starts)) + results.trainingStarts
        let hadRiders = !session.onCourse.isEmpty
        guard results.endIfIdle(activities: activities, allowed: allowed, now: now, raiseFloor: !demoOnly) else { return }
        // После перерыва уже снова катаются (пульт, телефон в кармане) — их не трогаем и датчик не сбрасываем: их
        // финиши придут после конца, и плашка предложит начать с них новую тренировку. Забытые до конца — снять.
        let end = results.trainingEnd ?? now
        if session.onCourse.contains(where: { $0.startedAt > end }) {
            dropForgottenRiders(startedBefore: end, now: now)
            return
        }
        session.clearCourse()
        ble.resetAfterClearingCourse(hadRiders: hadRiders, watching: false)
    }

    /// Продолжить тренировку, закончившуюся сама, если поздние заезды по времени не дальше 2 ч от её конца.
    private func reopenIfContinued() {
        guard !SessionRole.isWatching, CompetitionStore.shared.active == nil, !results.isTrainingActive,
              results.autoEndedAt != nil else { return }
        guard !ble.demoMode else { return }
        results.reopenIfContinued(starts: session.onCourse.map(\.startedAt) + [parallel.realHeatStart].compactMap { $0 })
    }

    /// Старты тех, кто на трассе, — в тренировку: они держат её и после того, как спортсмена убрали без результата
    /// («Сброс», «Убрать с трассы» — например, датчик не работал). Убирает старт только «Не стартовал»
    /// (проверка 10.12.2026: снятие без результата опускало отметку до начала тренировки).
    private func noteCourseStarts() {
        results.settleDismissedRiders(onCourse: Set(session.onCourse.map(\.bib)))
        guard !ble.demoMode else { return }
        results.noteStarts(session.onCourse.flatMap { [$0.startedAt] + ($0.crossedAt.map { [$0] } ?? []) })
    }

    /// Снять с трассы забытых (стартовали до конца тренировки), не трогая тех, кто катается после перерыва.
    /// Последовательный старт: датчик сам держит очередь — снимаем и у него, как при ручном финише, иначе
    /// следующий финиш достался бы забытому (проверка 09.12.2026).
    private func dropForgottenRiders(startedBefore end: Date, now: Date) {
        let turn = session.variant.timerMode == .turn && !ble.demoMode
        for s in session.onCourse where s.startedAt <= end {
            // Наблюдатель на мосту датчику не шлёт: снимает у себя, а ответ датчика «DNF» на «снять» ведущего за этого
            // спортсмена пропустит — он не достанется едущему (проверка 09.12.2026).
            if turn, ble.isBridgeObserver { session.leaveToLeader(s.bib, now: now) }
            else if turn, session.dropFromSensorQueue(s.bib) {
                if ble.canSendToSensor { session.expectSensorDNF(); ble.send(Cmd.dnf) }
                else if !ble.isBridgeObserver { session.keepSensorGhost(s.bib) }
            }
            session.remove(s.bib, at: now)
        }
        if turn {
            for _ in 0..<session.sensorGhostsToDrop(canSend: ble.canSendToSensor) { session.expectSensorDNF(); ble.send(Cmd.dnf) }
        }
    }

    /// Ответы датчика, похожие на время, записываются в протокол открытой гонки.
    /// В лыжной гонке результат получает первый стартовавший из тех, кто на трассе.
    private func wireResults() {
        let manager = ble
        let store = results
        let race = session
        let lanes = parallel
        let names = roster
        names.installBuiltinIfNeeded(RosterStore.builtinAthletes())
        store.lookup = { [weak names] bib in names?.athlete(bib) }
        // Идёт соревнование — результаты получают его id и номер попытки.
        store.competitionTag = { CompetitionStore.shared.active?.id }
        // Новая тренировка: цели, заданные заранее на день, переходят в неё (09.12.2026).
        store.onTrainingStart = { AthleteGoals.adoptDayGoals(intoTrainingAt: $0) }
        // Страница живых результатов для родителей: текущее соревнование / тренировка, «На трассе», сетка.
        LiveServer.shared.snapshot = { [weak store, weak race, weak names] in
            guard let store, let race else { return .empty }
            // Копии наблюдателя (без номеров) родителям не показываем: телефон мог стать ведущим позже (перепроверка 08.12).
            let copy = ResultsStore.observerCopyMode
            return LiveSnapshot.make(items: store.items.filter { $0.mode != copy }, boardItems: store.sharedItems().filter { $0.mode != copy },
                                     competition: CompetitionStore.shared.active, bracket: BracketStore.shared.bracket,
                                     onCourse: race.onCourse, name: { names?.name($0) }, bounds: store.bounds)
        }
        LiveServer.shared.restoreIfNeeded()
        // Общая сессия для тренеров: результаты текущей тренировки или соревнования, «На трассе», условия.
        CoachSessionHost.shared.payload = { [weak store, weak race, weak lanes] in
            let f = DateFormatter()
            f.locale = Locale(identifier: "ru_RU")
            f.dateFormat = "d MMMM"
            // Дата и условия — той тренировки, чьи результаты отдаются (закончена вчера — вчерашние).
            let day = store?.sharedItems().map(\.date).max() ?? store?.currentDay ?? Date()
            let comp = CompetitionStore.shared.active
            // Копии наблюдателя (без номеров) другим тренерам не отдаём — как и родителям (аудит 08.12.2026).
            let copy = ResultsStore.observerCopyMode
            let items = (comp.map { c in store?.items.filter { $0.competition == c.id } ?? [] } ?? (store?.sharedItems() ?? []))
                .filter { $0.mode != copy }
            // Параллельный старт: «на трассе» — номера дорожек, у которых ещё нет результата
            // (финиш по сети видит их и может поставить DNF).
            var course = race?.onCourse ?? []
            if race?.variant == .parallel, course.isEmpty, let lanes {
                // Время старта заезда, а не «сейчас»: иначе содержимое сессии менялось каждые 3 с (выгрузка в
                // облако без изменений), а «в пути» у второго тренера было всегда ≈0 (проверка 09.12.2026).
                let started = race?.lastStartAt ?? lanes.heatStartedAt ?? store?.trainingStart ?? Date()
                course = lanes.lanes.filter { $0.resultID == nil && $0.bib > 0 }.map { Starter(bib: $0.bib, startedAt: started) }
            }
            return CoachSessionPayload(title: "Тренировка \(f.string(from: day))",
                                       coach: CoachSessionHost.shared.coachName,
                                       updated: Date(), results: items, onCourse: course,
                                       conditions: store?.conditions(for: day) ?? TrainingConditions(),
                                       competition: comp?.name,
                                       roster: RosterStore.shared.leaderList, today: RosterStore.shared.active.athletes.map(\.bib),
                                       trainings: store.map { s in
                                           let dates = items.map(\.date)
                                           guard let lo = dates.min(), let hi = dates.max() else { return [] }
                                           // Конец идущей — последний результат, а не «сейчас»: иначе содержимое
                                           // менялось бы каждые 3 с и сессия выгружалась бы в облако без изменений.
                                           return s.trainingsForBackup(now: hi).filter { $0.start <= hi && lo <= $0.end }
                                       })
        }
        if CoachSessionHost.shared.sharing { CoachSessionHost.shared.enable(true) }
        CoachSessionHost.shared.start()
        // Результаты в интернет: страница в Яндекс Облаке и пост в Telegram-канале (если включены).
        // Только с ведущего телефона: наблюдатель держит копию без номеров (аудит 08.12.2026).
        CloudLive.shared.canPublish = { [weak manager] in
            !(manager?.isBridgeObserver ?? false) && !SessionRole.isWatching
        }
        CloudLive.shared.start()
        LiveActivityController.shared.configure(results: store, session: race)
        ExternalBoard.shared.configure(results: store, session: race, roster: names)
        // Живые финиши без номера журнала, по порядку. «@logged» может прийти и позже 5 секунд.
        var pendingLog: [(id: RaceResult.ID, at: Date)] = []
        // Отсечки (t1, t2, …), пришедшие после старта: прикрепляются к следующему финишу.
        var pendingSplits: [Int: Double] = [:]
        // Финиши пульта, уже принятые: пульт повторяет событие, если подтверждение моста потерялось, а мост после
        // перезагрузки (или долгой пачки сообщений) не узнаёт повтор — второй «F» давал вторую запись (стенд 08.12.2026).
        var seenPultFinishes: [(key: String, at: Date)] = []
        // Финиши дорожек из строк «Num …»: датчик повторяет их, например, в ответ на «?z».
        var seenNumFinishes: [(line: String, at: Date, id: UUID?)] = []

        // Голосом: время, место среди спортсменов этой попытки / тренировки.
        let announce: (RaceResult) -> Void = { [weak store] r in
            guard Announcer.voiceOn, let store else { return }
            let pool = LiveActivityController.pool(items: store.items, boardItems: store.boardItems,
                                                   competition: CompetitionStore.shared.active)
            Announcer.shared.result(r, place: LiveActivityController.place(of: r, in: pool)?.place)
        }

        // Последовательный старт: снятые раньше в приложении (не первыми) стали первыми у датчика — снять их и у
        // него («#u»); его ответы «DNF» на это — не сходы (аудит 08.12.2026).
        let dropSensorGhosts: () -> Void = { [weak race, weak manager] in
            guard let race, let manager, race.variant == .turn, !manager.demoMode else { return }
            for _ in 0..<race.sensorGhostsToDrop(canSend: manager.canSendToSensor) { race.expectSensorDNF(); manager.send(Cmd.dnf) }
        }

        // Новый финиш в реальном времени (датчик или пульт): ролик, отсечки, сигнал, голос.
        let liveFinish: (RaceResult) -> Void = { [weak store] saved in
            guard let store else { return }
            pendingLog.append((saved.id, Date()))
            // Телефон на финише с видео: ролик вокруг этого финиша — к результату.
            FinishVideoRecorder.shared.captureFinish(at: saved.date, total: saved.seconds, name: saved.id.uuidString) { [weak store] file in
                store?.setVideo(file, for: saved.id)
            }
            if !pendingSplits.isEmpty {
                // В системе из двух датчиков «Int 1» приходит вместе с итогом и равен ему — это не отсечка.
                let total = TimeParser.seconds(from: saved.text)
                let splits = pendingSplits.keys.sorted().compactMap { pendingSplits[$0] }
                    .filter { s in total.map { abs($0 - s) > 0.005 } ?? true }
                store.setSplits(splits, for: saved.id)
                pendingSplits = [:]
            }
            FinishSignal.play()
            // Копию чужой тренировки голосом не объявляем: номер в ней неизвестен (объявляет стартовый телефон).
            if saved.mode != ResultsStore.observerCopyMode { announce(saved) }
        }

        // Записи журнала моста: результаты, пропущенные без связи, или вся история.
        // Старт из журнала моста: живая строка «Start …» не дошла (обрыв связи). Только свежие —
        // старый старт из истории не должен отмечать тех, кто едет сейчас. true — это строка старта.
        // `bib` — номер из записи журнала («@rec»): если телефон не знал об этом старте (лыжи вёл пульт, телефон был
        // без связи), спортсмен с этим номером заводится на трассе. № 999 — пробный заезд, не заводим.
        let journalStart: (String, Date, Int?) -> Bool = { [weak race, weak store] text, at, bib in
            guard let session = race, case .start(let number) = SensorReply.parse(text) else { return false }
            // Проверка луча ещё открыта: старт из журнала номер не открывает.
            if BeamCheck.shared.on { return true }
            // Старт старше 10 минут (телефон был без связи дольше, старты вёл пульт): едущих им не отмечаем, но того,
            // о ком телефон не знал, заводим по номеру записи — если после этого старта у него нет результата
            // (находка 10.12.2026: его финиш оставался без номера).
            if Date().timeIntervalSince(at) >= 600 {
                if let bib, bib != TrialRun.bib, session.takeStartLine(text) {
                    let when = SensorStartClock.shared.crossing(line: text, receivedAt: at, learn: false)
                    session.journalOldStart(bib, at: when) { b, since in
                        store?.items.prefix(400).contains { $0.athlete == b && $0.date >= since } ?? false
                    }
                }
                return true
            }
            guard session.takeStartLine(text) else { return true }
            session.lateSensorStart(number: number, at: SensorStartClock.shared.crossing(line: text, receivedAt: at, learn: false),
                                    journalBib: bib == TrialRun.bib ? nil : bib)
            return true
        }

        let importRecord: (BridgeRecord) -> Bool = { [weak store, weak race, weak lanes] rec in
            // Строки пробного заезда из журнала моста — не результаты.
            if TrialRun.shared.covers(text: rec.text, at: rec.date) { return false }
            // № 999 в журнале — номер пробного заезда (мост пишет последний «#n»). Пробные заезды приложение помнит
            // только до перезапуска, и «Загрузить всю историю с моста» вносила их в протокол как «№ 999» (08.12.2026).
            if rec.athlete == TrialRun.bib { return false }
            if rec.isNew, let date = rec.date, journalStart(rec.text, date, rec.athlete) { return false }
            guard let results = store, let session = race,
                  !results.hasBridgeSeq(rec.seq, text: rec.text), ResultDetector.looksLikeTime(rec.text) else { return false }
            let when = rec.date ?? Date()
            // Этот финиш уже принят в реальном времени — запись журнала только помечает его,
            // «На трассе» не трогается (иначе его время досталось бы следующему).
            if results.attachBridgeSeq(rec.seq, text: rec.text, near: when) { return false }
            if let id = results.liveMatch(rec.text, near: rec.date) {
                results.tagBridgeSeq(rec.seq, for: id)
                return false
            }
            // Удалённый результат журнал не возвращает — ни «Загрузить всю историю», ни поздний «@logged» (аудит 09.12.2026).
            // Проверка — после приклеивания к живым: живой результат с той же строкой не удалён, номер записи — ему.
            if results.wasDeleted(seq: rec.seq, text: rec.text, near: rec.date) { return false }
            let queued = session.variant != .parallel
            let current = UserDefaults.standard.object(forKey: SettingKey.athlete) as? Int ?? 1
            // Очередь «на трассе» и текущий номер — только для свежих записей: старый финиш
            // не должен снимать с трассы тех, кто едет сейчас.
            // Запись без времени сделана в прошлое включение моста, когда телефона рядом не было (мост не знал,
            // который час). Это заведомо не «только что»: раньше такой финиш считался свежим — снимал с трассы
            // того, кто едет сейчас, и объявлялся голосом.
            let fresh = rec.isNew && rec.date != nil && Date().timeIntervalSince(when) < 600
            // Запись пришла с опозданием (после переподключения): за это время трассу могли очистить, сменить
            // режим, стартовали другие. «Первый на трассе» и «текущий номер» тогда чужие — номер только по
            // времени старта, иначе без номера с пометкой (прогон 27.11: 6 из 146 финишей из журнала ушли чужим).
            let recent = fresh && Date().timeIntervalSince(when) < 20
            let match = fresh && queued ? session.finisherMatch(runTime: TimeParser.seconds(from: rec.text), at: when) : nil
            let fromQueue = match.flatMap { $0.byTime || recent ? $0.bib : nil }
            let usesCurrent = recent && session.variant != .ski && session.variant != .parallel
            // Номер в записи журнала — последний «#n», который мост отправил датчику, то есть тот, кого взвели
            // последним, а не тот, кто финишировал. Для свежих записей очередь «на трассе» знает больше;
            // номер моста — только для старой истории, когда этого телефона рядом не было.
            // Параллельный старт: строка журнала хранится целиком, с номером финишного датчика — дорожка и номер
            // по нему, как у живого финиша (07.12.2026; раньше такие финиши приходили без дорожки и номера).
            // Только свежая запись, только дорожка по номеру датчика (не «первая свободная») и только пока у этой
            // дорожки в текущем заезде ещё нет результата — старую запись к новому заезду не пристёгиваем.
            let journalLane: Int? = ParallelHeat.journalLane(rec.text, fresh: fresh, variant: session.variant, heat: lanes)
            let laneBib: Int? = journalLane.flatMap { lanes?.bib(lane: $0) }
            let athlete = laneBib ?? fromQueue ?? (fresh ? nil : rec.athlete) ?? (usesCurrent ? current : nil)
            if fresh, BeamCheck.shared.on { return false }
            if fresh {
                let startedAt = athlete.flatMap { bib in session.onCourse.first { $0.bib == bib } }.map { $0.crossedAt ?? $0.startedAt }
                if results.parkFinish(line: rec.text, at: when, variant: session.variant, hasLane: journalLane != nil,
                                      athlete: athlete, startedAt: startedAt) { return false }
            }
            let saved = results.consider(rec.text, athlete: athlete,
                                         mode: rec.isNew && rec.date != nil ? session.variant.title : ResultsStore.journalMode,
                                         lastCommand: nil, now: when,
                                         bridgeSeq: rec.seq, fromBridgeLog: true)
            if let saved, fromQueue == nil, usesCurrent, saved.athlete == current {
                results.flagBib(RaceSession.currentNote, for: saved.id)
            }
            if let saved, fresh, !recent, saved.athlete == nil {
                results.flagBib(RaceSession.lateJournalNote, for: saved.id)
            }
            // Номер взят не по времени старта — как и у живого финиша, пометка «Проверить номер».
            if let saved, let fromQueue, saved.athlete == fromQueue, let match {
                if match.guessed { results.flagBib(RaceSession.guessNote, for: saved.id) }
                else if match.ambiguous {
                    results.flagBib(session.doubtNote(for: fromQueue, runTime: TimeParser.seconds(from: rec.text), at: when), for: saved.id)
                }
            }
            if let saved, session.takeStrayFinish(saved.athlete) { results.flagBib(RaceSession.strayNote, for: saved.id) }
            if let saved, let lane = journalLane {
                lanes?.record(saved, lane: lane)
                results.setLane(lane, name: lanes?.name(lane), for: saved.id)
                if let lanes { lanes.writeProtocol(lanes.lanes, into: results) }
            }
            if saved != nil, let fromQueue {
                if session.variant == .shortTrack, let s = saved { session.lapFinished(fromQueue, at: s.date) }
                else { session.finished(fromQueue, at: saved?.date ?? Date()); dropSensorGhosts() }
            }
            if let saved, fresh { announce(saved) }
            return saved != nil
        }
        manager.onBridgeRecord = importRecord

        // Мост записал строку в журнал: «@logged N строка». Сверяем с принятым вживую;
        // если живая строка не дошла (разорвалась в эфире) — финиш берётся из уведомления моста.
        manager.onBridgeLogged = { [weak store] seq, text, arrived in
            guard let store else { return }
            let now = Date()
            pendingLog.removeAll { now.timeIntervalSince($0.at) > 120 }
            guard let text else {
                // Старая прошивка: «@logged N» без текста — номер получает первый живой финиш без номера.
                if !pendingLog.isEmpty { store.tagBridgeSeq(seq, for: pendingLog.removeFirst().id) }
                return
            }
            if case .split = SensorReply.parse(text) { return }
            if TrialRun.shared.covers(text: text, at: now) { return }
            if journalStart(text, arrived, nil) { return }
            guard ResultDetector.looksLikeTime(text) else { return }
            if store.attachBridgeSeq(seq, text: text, near: now) {
                pendingLog.removeAll { item in store.items.first { $0.id == item.id }?.bridgeSeq != nil }
                return
            }
            _ = importRecord(BridgeRecord(seq: seq, date: arrived, athlete: nil, text: text, isNew: true))
        }

        // Проверка радио делает сброс датчика — во время забега её не запускаем.
        manager.raceInProgress = { [weak race] in !(race?.onCourse.isEmpty ?? true) }

        manager.onSensorLine = { [weak manager, weak store, weak race, weak lanes] raw in
            guard let ble = manager, let results = store, let session = race else { return }
            var line = raw
            // Параллельный старт: финиш дорожки приходит только строкой «Num 1 Res: …» (живой датчик, 20.12.2026).
            var numFinish = false
            if session.variant == .parallel, lanes?.heatStartedAt != nil {
                seenNumFinishes.removeAll { Date().timeIntervalSince($0.at) > 900 }
                if let finish = results.parallelNumFinish(raw, seen: seenNumFinishes) { line = finish; numFinish = true }
            }
            // «Num … Fin: …» — только сверка номера с уже записанным финишем, ни нового финиша, ни сдвига
            // трассы, ни пробного заезда (аудит 07.12.2026).
            if results.checkNumLine(line) { return }
            // Проверка луча: пересечение пищит и на экран, в протокол не пишется, номер не расходуется.
            if BeamCheck.shared.absorb(line) {
                if case .finish = SensorReply.parse(line) { BeamCheck.shared.armLater(ble) }
                return
            }
            // Пробный заезд: его старт и финиш — только на экране «Пробный заезд», не в протокол.
            if TrialRun.shared.consume(line) { return }
            let reply = SensorReply.parse(line)
            // Отсечка: запоминаем до финиша. При нескольких на трассе (кроме режима «По времени»)
            // и в параллельном старте нельзя понять, чья она, — не прикрепляем.
            if case .split(let index, let seconds) = reply {
                if session.variant == .timeTrial || (session.variant != .parallel && session.onCourse.count <= 1) {
                    pendingSplits[index] = seconds
                }
                return
            }
            // Датчик сообщил настоящий старт (луч или калитка) — спортсмен действительно на трассе.
            if case .start(let number) = reply {
                // Уже пришла уведомлением журнала моста (живая строка задержалась) — второй раз не учитываем.
                guard session.takeStartLine(line) else { return }
                // Соревнование, лыжи: после принятого старта канал глухой. Пульт подтвердил — эта волна его старт.
                if session.dropsGateWave(competition: CompetitionStore.shared.active != nil) {
                    return
                }
                session.takePultConfirmedWave()
                if session.variant != .turn || session.onCourse.isEmpty { pendingSplits = [:] }
                // Момент старта — по часам датчика из строки «Start n: гг/мм/дд чч-мм-сс», если строка дошла
                // с задержкой (повторы в эфире, переподключение). Часы телефона — только когда строка дошла.
                // Момент прихода на мост (мост 2.8 присылает отметку): рывок Wi-Fi телефона не сдвигает старт.
                let received = ble.lineArrivedAt
                let crossed = SensorStartClock.shared.crossing(line: line, receivedAt: received, trusted: ble.lineTrusted)
                // Строка старта опоздала (мост досылает накопленное после пропадания связи) — финиш, пришедший
                // с ней одной пачкой, тоже опоздал: его момент считается от старта, а не от прихода.
                if received.timeIntervalSince(crossed) > SensorStartClock.lateAfter { session.noteLateLine(at: received) }
                session.noteStartLine(at: received)
                // Число в «Start N» бывает счётчиком датчика, а не номером (живой датчик, 20.12.2026).
                let turnBib: Int? = session.variant == .turn ? number.flatMap {
                    session.turnBib($0, at: crossed, pultGate: ble.pult.waitingGate, pultQueue: ble.pult.queue.map(\.bib),
                                    observer: ble.isBridgeObserver || ble.pult.online)
                } : nil
                if let turnBib, session.takeDisownedStart(turnBib, at: crossed) {
                    // Датчик был взведён на номер убранного «Не стартовал»: пересечение ничьё, у датчика его снимем.
                    dropSensorGhosts()
                } else if let turnBib {
                    // Последовательный старт: номер уже в очереди. Живая строка только отмечает пересечение
                    // на его месте. `started` ставил бы его в конец и писал в блок «номер + 1».
                    session.liveTurnStart(turnBib, at: crossed)
                } else if session.variant == .turn, number != nil {
                    // Калитку открыли без взвода: спортсмена за этим стартом нет.
                    session.noteStrayStart(at: crossed)
                } else if !session.hasWaitingStarter, !session.gateArmedForNobody, let number, number != TrialRun.bib,
                          ble.pult.waitingGate == number || ble.pult.queue.contains(where: { $0.bib == number }) {
                    // Старты ведёт пульт, а его «S» нет: пульт был без радио и строку не получил (мост её выбросил) или
                    // событие ещё в пути. Номер в строке — тот, кого пульт взвёл (#n): он на трассе с этим моментом.
                    // Раньше старт пропадал, и финиш этого спортсмена доставался другому (сквозной стенд 08.12.2026).
                    session.lateSensorStart(number: number, at: crossed, journalBib: number)
                } else if session.sensorStarted(at: crossed) {
                    session.holdStartGate(competition: CompetitionStore.shared.active != nil)
                }
                return
            }
            let defaults = UserDefaults.standard
            let current = defaults.object(forKey: SettingKey.athlete) as? Int ?? 1
            // Последовательный старт: датчик снял спортсмена (#u → «DNF») — первый на трассе сошёл.
            if session.variant == .turn, line.trimmingCharacters(in: .whitespaces).uppercased() == "DNF",
               session.consumeSensorDNF() {
                return   // ответ на ручной финиш: спортсмен уже записан со временем
            }
            // Первым у датчика — уже снятый в приложении (наблюдатель снял забытого, ведущий прислал «снять»):
            // ответ его, едущему он не достаётся (проверка 09.12.2026).
            if session.variant == .turn, line.trimmingCharacters(in: .whitespaces).uppercased() == "DNF",
               session.consumeHeadGhost() {
                dropSensorGhosts()
                return
            }
            // Наблюдатель: ведущий снимает забытого с прошлой тренировки — это не сход, в протокол не пишем
            // (у ведущего такой записи нет; проверка 09.12.2026).
            if session.variant == .turn, ble.isBridgeObserver, line.trimmingCharacters(in: .whitespaces).uppercased() == "DNF",
               let bib = session.sensorHead, let s = session.onCourse.first(where: { $0.bib == bib }),
               results.startedBeforeCurrentTraining(s.startedAt, activities: ResultsStore.ownActivityDates(results.currentItems)
                    + session.onCourse.map(\.startedAt) + results.trainingStarts) {
                session.remove(bib)
                dropSensorGhosts()
                return
            }
            if session.variant == .turn, line.trimmingCharacters(in: .whitespaces).uppercased() == "DNF",
               let bib = session.sensorHead ?? session.nextFinisher {
                session.finished(bib)
                results.addManual("DNF", athlete: bib, mode: session.variant.title, demo: ble.demoMode)
                dropSensorGhosts()
                return
            }
            // Лыжи и последовательный старт: результат — тому, чей старт был «время забега» назад,
            // иначе первому стартовавшему из тех, кто на трассе.
            let queued = session.variant != .parallel
            // Момент прихода строки на мост, если мост прислал отметку (2.8), иначе — на телефон.
            let arrived = ble.lineArrivedAt
            let runTime = TimeParser.seconds(from: line)
            // Время заезда указывает на старт снятого в приложении: датчик снял его у себя этим финишем — ожидание
            // «#u» или ответа ведущего снимается (проверка 10.12.2026).
            if session.variant == .turn { session.takeGhostFinish(runTime: runTime, at: arrived) }
            var match = queued ? session.finisherMatch(runTime: runTime, at: arrived, unsure: ble.lineUnsure) : nil
            // Финиш в запоздавшей пачке (Wi-Fi телефона пропадал, мост досылает старт и финиш вместе):
            // номер и момент финиша — по старту и времени заезда (проверено 05.12.2026: без этого — «Проверить номер»
            // и резервное время на 17 с больше настоящего).
            var finishedAt = arrived
            // Момент финиша неизвестен (пачка, а сдвиг часов датчика ещё не узнан) — резервное время не считаем.
            var backupKnown = true
            if queued, session.variant != .shortTrack, match?.byTime != true,
               let runTime, let late = session.lateFinisher(runTime: runTime, at: arrived) {
                match = (late.bib, true, false, late.ambiguous)
                finishedAt = late.finishedAt
                backupKnown = late.exact
            }
            let fromQueue = match?.bib
            // Параллельный старт: номер — с дорожки (по номеру финишного датчика в строке).
            // Финиш стартовал до «Старт готов» этого заезда — строка опоздала, он из прошлого заезда: дорожке
            // нового заезда его не отдаём, номер — с дорожки прошлого (аудит 08.12.2026).
            let lateHeat: ParallelHeat.Lane? = {
                guard session.variant == .parallel, let lanes, let runTime,
                      lanes.belongsToPrevious(start: arrived.addingTimeInterval(-runTime)) else { return nil }
                return lanes.previousLane(for: line)
            }()
            let fromPreviousHeat = session.variant == .parallel && runTime.map { lanes?.belongsToPrevious(start: arrived.addingTimeInterval(-$0)) ?? false } == true
            let lane = session.variant == .parallel && !fromPreviousHeat ? lanes?.laneFor(line: line) : nil
            let laneHadResult = lane.map { lanes?.hasResult(lane: $0) ?? false } ?? false
            let laneBib = fromPreviousHeat ? (lateHeat?.resultID == nil ? lateHeat?.bib : nil) : lane.flatMap { lanes?.bib(lane: $0) }
            // Тренировкой управляет другой телефон (этот — наблюдатель на мосту): номера знает только он.
            // Финиш здесь — копия без номера (к ней цепляется ролик финиша), без голоса и без сдвига номера.
            // Исключение — последовательный старт: номер приходит в строке старта от датчика и здесь верен.
            if ble.isBridgeObserver, session.variant != .turn {
                if let copy = results.consider(line, athlete: nil, mode: ResultsStore.observerCopyMode,
                                               lastCommand: ble.lastSensorCommand, demo: ble.demoMode) {
                    liveFinish(copy)
                }
                return
            }
            let parallel = session.variant == .parallel
            // Номер: лыжи — только по старту; параллельный старт — только с дорожки (без дорожки — пустой,
            // а не «текущий номер» телефона); остальные — по старту, иначе «текущий номер» с пометкой.
            let athlete: Int? = session.variant == .ski ? fromQueue : parallel ? laneBib : (fromQueue ?? current)
            let startedAt = athlete.flatMap { bib in session.onCourse.first { $0.bib == bib } }.map { $0.crossedAt ?? $0.startedAt }
            let hasLane = parallel && (lane != nil || lateHeat != nil)
            // Блок 5 с, повторный финиш и импульс параллели без дорожки — в «Не в зачёт», не на номер.
            if results.parkFinish(line: line, at: finishedAt, variant: session.variant, hasLane: hasLane,
                                  athlete: athlete, startedAt: startedAt) {
                return
            }
            // Если этот финиш уже записан по пульту (то же время), второй записи не будет.
            let saved = results.consider(line, athlete: athlete, mode: session.variant.title,
                                         lastCommand: ble.lastSensorCommand, now: finishedAt, demo: ble.demoMode)
            guard let saved else { return }
            if numFinish { seenNumFinishes.append((raw, Date(), saved.id)) }
            // Номер под сомнением — пометка «Проверить номер» с причиной.
            var note: String?
            if parallel, fromPreviousHeat {
                note = laneBib == nil ? "финиш прошлого заезда пришёл после «Старт готов», у дорожки уже было время — номер не поставлен"
                                      : "финиш прошлого заезда пришёл после «Старт готов»"
            } else if parallel {
                if laneBib == nil { note = "дорожка не определилась — номер не поставлен" }
                else if laneHadResult { note = "у дорожки уже есть финиш в этом заезде" }
                else if (lanes?.lanes.count ?? 0) > 1, lanes?.laneIsFromSensor(line: line) != true {
                    // Номера датчика нет или он чужой (Fin9 при двух дорожках) — дорожка выбрана первой свободной.
                    note = ParallelHeat.sensorNumber(in: line).map { "датчик № \($0) не соответствует дорожкам — выбрана первая свободная" }
                        ?? RaceSession.laneGuessNote
                }
            } else if saved.athlete == fromQueue, fromQueue != nil {
                if match?.guessed == true { note = RaceSession.guessNote }
                else if match?.ambiguous == true { note = session.doubtNote(for: fromQueue, runTime: runTime, at: arrived, unsure: ble.lineUnsure) }
            } else if fromQueue == nil, session.variant != .ski, saved.athlete == current {
                note = RaceSession.currentNote
            }
            // Калитку пересекли без спортсмена (отменённый старт), пока этот ехал: датчик мог считать от того
            // пересечения (аудит 08.12.2026).
            if session.takeStrayFinish(saved.athlete) { note = note.map { $0 + "; " + RaceSession.strayNote } ?? RaceSession.strayNote }
            // Его вернули на трассу правкой «Другой номер», и датчик вёл его по старту того, кто финишировал раньше:
            // время датчика — от чужого старта, верное — резервное по старту (находка 10.12.2026).
            if let b = fromQueue, session.onCourse.first(where: { $0.bib == b })?.slotAt != nil {
                note = note.map { $0 + "; " + RaceSession.slotNote } ?? RaceSession.slotNote
            }
            if let note { results.flagBib(note, for: saved.id) }
            liveFinish(saved)
            if fromPreviousHeat, let late = lateHeat {
                if late.resultID == nil { lanes?.recordPrevious(saved, lane: late.id) }
                results.setLane(late.id, name: lanes?.name(late.id), for: saved.id)
                if let lanes { lanes.writeProtocol(lanes.previous, into: results) }
                return
            }
            if let lane {
                lanes?.record(saved, lane: lane)
                results.setLane(lane, name: lanes?.name(lane), for: saved.id)
                if let lanes { lanes.writeProtocol(lanes.lanes, into: results) }
                return
            }
            if let fromQueue {
                let starter = session.onCourse.first { $0.bib == fromQueue }
                results.setBackup(backupKnown ? BackupTime.runTime(crossedAt: starter?.crossedAt, finishedAt: saved.date) : nil,
                                  for: saved.id)
                // Шорт-трек: финиш — это круг. Спортсмен остаётся на трассе, следующий круг — от этого момента
                // (раньше его снимали, и второй круг уходил на «текущий номер» телефона).
                if session.variant == .shortTrack { session.lapFinished(fromQueue, at: saved.date) }
                else { session.finished(fromQueue, at: saved.date); dropSensorGhosts() }
            } else if !parallel, session.variant != .ski, defaults.bool(forKey: SettingKey.autoIncrement) {
                defaults.set(min(999, current + 1), forKey: SettingKey.athlete)
            }
        }

        // Этот телефон стал оператором: включаем сессию тренера (страница на телефоне, с ключом) и отдаём
        // мосту её адрес в сети моста — новые телефоны сразу смогут «Смотреть текущую тренировку».
        // Этот телефон — наблюдатель на мосту: список спортсменов берётся у ведущего телефона
        // (при подключении и раз в минуту, пока наблюдатель), чтобы имена и номера везде совпадали.
        manager.onSharedTraining = { [weak manager] url in
            Task { @MainActor in
                var r = URLRequest(url: url, cachePolicy: .reloadIgnoringLocalCacheData)
                r.timeoutInterval = 4
                guard let (data, resp) = try? await URLSession.shared.data(for: r),
                      (resp as? HTTPURLResponse)?.statusCode == 200,
                      let p = CoachSessionPayload.decode(data), let list = p.roster, !list.isEmpty,
                      manager?.bridgeRole != .operatorRole else { return }
                if RosterStore.shared.adoptLeader(list, today: p.today ?? []) {
                    manager?.note("список спортсменов взят с ведущего телефона: \(list.count)")
                }
            }
        }

        manager.shareURLProvider = {
            LiveServer.shared.start()
            let host = CoachSessionHost.shared
            host.ensureToken()
            if !host.sharing { host.sharing = true; host.start() }
            let urls = host.localURLs.map(\.url)
            return urls.first { $0.contains("//192.168.4.") } ?? urls.first
        }

        // Правки с телефона на финише применяются сразу; в истории результата — кто правил («Финиш · iPad»).
        LiveServer.shared.onEdit = { [weak store, weak race, weak lanes, weak manager] e in
            guard let results = store, let session = race else { return false }
            /// Результат на дорожке параллельного старта показывает то же, что в протоколе.
            func refreshLane(_ id: UUID) { if let r = results.items.first(where: { $0.id == id }) { lanes?.refresh(r) } }
            switch e.action {
            case .bib:
                guard let id = e.id, let before = results.items.first(where: { $0.id == id }),
                      results.remoteSetBib(e.bib, for: id, by: e.by) else { return false }
                // Настоящий финишировавший — с трассы (если стартовал раньше этого финиша), ошибочно снятый — обратно.
                // Последовательный старт: датчик снял у себя того, от чьего старта считал время, — очередь датчика
                // поправляется по времени заезда (находка 10.12.2026).
                session.bibEdited(from: before.athlete, to: e.bib, finishAt: before.date, runTime: before.seconds) { bib, since in
                    results.items.contains { $0.id != id && $0.athlete == bib && $0.date >= since }
                }
                dropSensorGhosts()
                return true
            case .ok:
                guard let id = e.id else { return false }
                return results.remoteConfirmBib(for: id, by: e.by)
            case .dnf:
                if let id = e.id {
                    guard results.remoteMarkDNF(for: id, by: e.by) else { return false }
                    refreshLane(id)
                    return true
                }
                guard let b = e.bib else { return false }
                // Сошёл — и у датчика: в последовательном старте снять из его очереди, в лыжах при пустой трассе —
                // сброс (находка 10.12.2026: время уходило следующему, финиш приходил без номера).
                if let m = manager {
                    let step = session.release(b, started: true, live: !m.demoMode, canSend: m.canSendToSensor,
                                               observer: m.isBridgeObserver, mayReset: !m.pultHoldsSensor)
                    switch step {
                    case .dropHead: m.send(Cmd.dnf)
                    case .reset: m.send(Cmd.reset)
                    case .none: break
                    }
                    dropSensorGhosts()
                } else {
                    session.remove(b)
                }
                results.remoteDNF(b, mode: session.variant.title, by: e.by)
                // Параллельный старт: дорожка этого спортсмена получает DNF и освобождается.
                if session.variant == .parallel, let dnf = results.items.first, let lane = lanes?.recordDNF(dnf, bib: b) {
                    results.setLane(lane, name: lanes?.name(lane), for: dnf.id)
                }
                return true
            case .dsq:
                guard let id = e.id, results.remoteDSQ(for: id, reason: e.reason, by: e.by) else { return false }
                refreshLane(id)
                return true
            case .hello:
                // «Можно ли мне править?» — на это отвечает сервер (EditorGate), протокол не меняется.
                return true
            }
        }

        // Пульт переподключился — отдать ему актуальный список «на трассе».
        manager.pultCourse = { [weak race] in
            (race?.onCourse ?? []).map { (bib: $0.bib, seconds: Int(Date().timeIntervalSince($0.crossedAt ?? $0.startedAt))) }
        }

        // Выносной пульт: его старты и сходы — в общий список «На трассе» и протокол,
        // чтобы результат с финиша получил правильный номер.
        manager.onPultEvent = { [weak manager, weak store, weak race, weak lanes] event in
            guard let results = store, let session = race else { return }
            // События пульта (старты, финиши, сходы) мост шлёт всем телефонам; обрабатывает их только
            // ведущий. Наблюдатель иначе завёл бы свою «На трассе» и вторую запись финиша.
            if manager?.isBridgeObserver == true {
                switch event { case .started, .finished, .dnf, .courseReset, .course: return; default: break }
            }
            switch event {
            case .started(let bib, _, let age):
                // Сообщение пульта могло прийти с опозданием (пульт хранит события, пока мост не на связи):
                // старт, уже отмеченный датчиком, не перезаписываем — иначе финиш искал бы старт не там.
                if session.onCourse.contains(where: { $0.bib == bib && $0.crossedAt != nil }) { return }
                if BeamCheck.shared.on { return }
                // Пульт 2.2 сообщает, сколько секунд назад был старт: момент — не приход сообщения (аудит 08.12.2026).
                // Старт старше 3 ч (так долго на трассе не держим — см. загрузку трассы) не заводим: раньше старт
                // старше часа становился «сейчас», и финиш искал его не там (находка 10.12.2026).
                if let age, age > RaceSession.courseMaxAge { return }
                let competition = CompetitionStore.shared.active != nil
                // Глухая калитка: старт с кнопки пульта принимаем только после его подтверждения.
                if session.dropsGateWave(competition: competition) { return }
                session.takePultConfirmedWave()
                session.started(bib, at: Date().addingTimeInterval(-(age ?? 0)), crossed: true)
                session.holdStartGate(competition: competition)
            case .dnf(let bib):
                guard session.onCourse.contains(where: { $0.bib == bib }) else { return }
                // Пульт 2.3 шлёт «#u» за сошедшего не первым, когда тот станет первым у датчика; 2.2 — сразу.
                // Версия ещё не пришла («V» после отложенных событий) — считаем пульт новым.
                let fw = manager?.pult.firmware
                session.pultDNF(bib, deferred: fw == nil || BLEManager.versionAtLeast(fw, 2, 3))
                results.addManual("DNF", athlete: bib, mode: session.variant.title)
                dropSensorGhosts()
            case .courseReset:
                session.clearCourse()
            case .course(let list):
                // Пульт вёл старты, пока телефон был без связи: добавить к себе тех, кого не знали
                // (кроме финишировавших и сошедших после своего старта).
                session.mergePultCourse(list.map { (bib: $0.bib, seconds: $0.seconds) }) { bib, since in
                    results.items.prefix(200).contains { $0.athlete == bib && $0.date >= since }
                }
            case .finished(let bib, let result):
                // Финиш пробного заезда, который пульт сообщил своим событием, — не в протокол (аудит 07.12.2026).
                if TrialRun.shared.coversPult(bib: bib, result: result) { return }
                // Тот же номер с тем же временем уже был — повтор события пульта, не новый финиш.
                let key = "\(bib) \(result)", now = Date()
                seenPultFinishes.removeAll { now.timeIntervalSince($0.at) > 900 }
                if seenPultFinishes.contains(where: { $0.key == key }) { return }
                seenPultFinishes.append((key, now))
                // Пульт показал финиш — записываем сразу. Строка датчика с тем же временем потом
                // отбрасывается (и наоборот: если датчик успел первым, пульт второй записи не делает).
                let pultBib = bib > 0 ? bib : nil   // 0 — у пульта никого не было на трассе
                // Номер считает телефон по времени старта. Пульт берёт первого в своей очереди — если очереди
                // разошлись, его номер чужой. Поэтому номер пульта — только когда телефон сам не нашёл по времени.
                let match = session.finisherMatch(runTime: TimeParser.seconds(from: result))
                let athlete: Int?
                var note: String?
                if match.byTime, let phoneBib = match.bib {
                    athlete = phoneBib
                    if let pultBib, pultBib != phoneBib { note = String(format: "пульт дал № %03d", pultBib) }
                    else if match.ambiguous { note = session.doubtNote(for: phoneBib, runTime: TimeParser.seconds(from: result), at: Date()) }
                } else if let pultBib {
                    athlete = pultBib
                } else {
                    athlete = match.bib
                    if match.guessed { note = RaceSession.guessNote }
                }
                let pultStart = athlete.flatMap { b in session.onCourse.first { $0.bib == b } }.map { $0.crossedAt ?? $0.startedAt }
                let pultLane = session.variant == .parallel && athlete.flatMap { lanes?.waitingLane(bib: $0) } != nil
                if BeamCheck.shared.on { return }
                if results.parkFinish(line: result, at: now, variant: session.variant, hasLane: pultLane,
                                      athlete: athlete, startedAt: pultStart) { return }
                if let saved = results.addFromPult(result, athlete: athlete, mode: session.variant.title) {
                    if session.takeStrayFinish(saved.athlete) { note = note.map { $0 + "; " + RaceSession.strayNote } ?? RaceSession.strayNote }
                    if let note { results.flagBib(note, for: saved.id) }
                    // Шорт-трек: финиш — круг, спортсмен остаётся на трассе (как и по строке датчика).
                    if let athlete {
                        if session.variant == .shortTrack { session.lapFinished(athlete, at: saved.date) }
                        else { session.finished(athlete, at: saved.date); dropSensorGhosts() }
                    }
                    // Параллельный старт: пульт раньше строки датчика. Дорожку заполняем сейчас — строка
                    // с тем же временем потом отбрасывается `consider` и на дорожку уже не сядет.
                    if session.variant == .parallel, let b = saved.athlete, let lane = lanes?.waitingLane(bib: b) {
                        lanes?.record(saved, lane: lane)
                        results.setLane(lane, name: lanes?.name(lane), for: saved.id)
                        if let lanes { lanes.writeProtocol(lanes.lanes, into: results) }
                    }
                    liveFinish(saved)
                } else if session.variant != .shortTrack,   // круг уже отмечен по строке датчика
                          let athlete, session.onCourse.contains(where: { $0.bib == athlete }),
                          let s = TimeParser.seconds(from: result),
                          results.items.prefix(20).contains(where: { $0.athlete == athlete && abs(($0.seconds ?? -1) - s) < 0.02 }) {
                    session.finished(athlete)
                    dropSensorGhosts()
                }
                // В протоколе у этого финиша другой номер, чем записал пульт (его очередь разошлась с телефоном):
                // поправить экран пульта и заново передать ему, кто на трассе (аудит 08.12.2026).
                if session.variant != .shortTrack, session.variant != .parallel,
                   let s = TimeParser.seconds(from: result),
                   let right = results.items.prefix(20).first(where: { !$0.isFromBridgeLog && abs(($0.seconds ?? -1) - s) < 0.02 })?.athlete,
                   right != bib {
                    ble.pultCorrectFinish(was: bib, now: right)
                }
            case .countdownDone:
                // Сигнал «СТАРТ» на пульте: следующая волна — старт с его кнопки.
                session.notePultStartReady(competition: CompetitionStore.shared.active != nil)
            case .command(let cmd):
                // «Старт готов» пульта (#T), в том числе перед отсчётом. Установка времени (#t…) — не оно.
                if StartGate.isPultReady(cmd) {
                    session.notePultStartReady(competition: CompetitionStore.shared.active != nil)
                }
            default:
                break
            }
        }
    }
}

struct ContentView: View {
    @EnvironmentObject var ble: BLEManager
    @StateObject private var hub = HubController()
    @AppStorage(SettingKey.appearance) private var appearanceRaw = Appearance.dark.rawValue
    @AppStorage(SettingKey.phonePlace) private var phonePlace = PhonePlace.start.rawValue
    @AppStorage(SettingKey.finishVideo) private var finishVideo = true
    @AppStorage(OnboardingView.doneKey) private var onboardingDone = false

    /// Камера финиша сама не включается — только кнопкой «Видео финиша» на «Тренировке».
    /// Здесь она лишь выключается, когда телефон больше не на финише или кнопку убрали в настройках.
    private func updateFinishVideo() {
        if phonePlace != PhonePlace.finish.rawValue || !finishVideo { FinishVideoRecorder.shared.stop() }
    }

    var body: some View {
        // Панель — под содержимым, а не поверх: нижние карточки экрана не прячутся за ней.
        VStack(spacing: 0) {
            TabView(selection: $hub.tab) {
                SkiRaceView()
                    .toolbar(.hidden, for: .tabBar)
                    .tag(0)
                // «Протокол» — результаты этой тренировки (та же «Статистика», открытая на текущей тренировке).
                StatsView(initialCurrent: true, asTab: true)
                    .toolbar(.hidden, for: .tabBar)
                    .tag(1)
                AthletesTab()
                    .toolbar(.hidden, for: .tabBar)
                    .tag(2)
                MoreTab()
                    .toolbar(.hidden, for: .tabBar)
                    .tag(3)
            }
            // Ведущий телефон, на который смотрят другие: свернуть приложение — у них остановятся
            // просмотр, табло и правки с финиша (iOS не держит сервер в фоне).
            if ble.bridgeRole == .operatorRole, ble.bridgePhones > 1 {
                Label("На вас смотрят ещё \(ble.bridgePhones - 1) устр. — не сворачивайте приложение",
                      systemImage: "eye.circle.fill")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.black)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 6)
                    .background(Color.yellow)
            }
            OnCourseBar()
            BigTabBar(tab: $hub.tab)
        }
        .background(Theme.background.ignoresSafeArea())
        .onAppear { updateFinishVideo() }
        .onChange(of: phonePlace) { place in if place != PhonePlace.finish.rawValue { FinishVideoRecorder.shared.stop() } }
        .onChange(of: finishVideo) { on in if !on { FinishVideoRecorder.shared.stop() } }
        // Другой телефон просит роль оператора — отдать её может только этот телефон (без ответа 30 с — остаётся здесь).
        // Окно, а не всплывающее меню: на iPad меню показывалось выноской, само закрывалось, и закрытие
        // засчитывалось как «Оставить себе» (журнал моста 05.12.2026: отказ через 3 с без нажатия).
        // Отвечают только кнопки; без ответа роль остаётся здесь по истечении 30 с — так решает мост.
        // Каждое окно — на своём невидимом виде: два .alert на одном виде iOS 16 не показывает — работает
        // только последний (05.12.2026, iPad iOS 16.7: запрос роли дошёл, окна не было).
        .background {
            Color.clear.alert("Смена оператора", isPresented: Binding(
                get: { ble.operatorRequest != nil },
                set: { _ in }
            )) {
                Button("Отдать роль") { ble.answerOperatorRequest(allow: true) }
                Button("Оставить себе", role: .cancel) { ble.answerOperatorRequest(allow: false) }
            } message: {
                Text("Телефон \(ble.operatorRequest ?? "") просит роль оператора: старты и команды датчику перейдут к нему. Без ответа за 30 секунд роль останется у вас.")
            }
        }
        // Телефон на финише просит право править протокол — разрешает судья на этом телефоне, один раз.
        .background { Color.clear.modifier(EditorRequestAlert()) }
        // Подключились к мосту, где уже идёт тренировка другого телефона.
        .sheet(isPresented: $ble.joinOffer) {
            // Просмотр открывается внутри этого же окна: второе окно поверх закрывающегося роняло
            // приложение на iPad (UIKit не даёт показать окно, пока предыдущее ещё уезжает).
            JoinTrainingSheet(ble: ble, onRole: { role in
                // Смотреть: роль этого телефона; что происходит на тренировке — сразу в этом окне.
                UserDefaults.standard.set(role.rawValue, forKey: SessionRole.storageKey)
                if role == .finish { phonePlace = PhonePlace.finish.rawValue }
                else if phonePlace == PhonePlace.finish.rawValue { phonePlace = PhonePlace.start.rawValue }
            }, onNew: {
                // Новая тренировка: попросить роль оператора — нынешний оператор подтвердит.
                // Своя тренировка ведётся «На старте» (не «Я смотрю»).
                if UserDefaults.standard.string(forKey: SessionRole.storageKey) == SessionRole.watch.rawValue {
                    UserDefaults.standard.set(SessionRole.start.rawValue, forKey: SessionRole.storageKey)
                }
                ble.becomeBridgeOperator()
            })
            .preferredColorScheme((Appearance(rawValue: appearanceRaw) ?? .dark).colorScheme)
        }
        .sheet(isPresented: $hub.isOpen) {
            // Тема меняется в настройках внутри этого листа — он должен перекраситься сразу.
            HubView().environmentObject(hub)
                .preferredColorScheme((Appearance(rawValue: appearanceRaw) ?? .dark).colorScheme)
        }
        // Первый запуск: три экрана «что это, как подключить, второй телефон» — один раз.
        .fullScreenCover(isPresented: Binding(get: { !onboardingDone }, set: { if !$0 { onboardingDone = true } })) {
            OnboardingView { connect in
                onboardingDone = true
                if connect {
                    hub.tab = 0
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) { hub.wizardRequested = true }
                }
            }
            .preferredColorScheme((Appearance(rawValue: appearanceRaw) ?? .dark).colorScheme)
        }
        // Бывшая вкладка «Сегодня»: настройки тренировки и соревнование — окном из «Ещё».
        .sheet(isPresented: $hub.todayOpen) {
            TodayView(asSheet: true)
                .environmentObject(hub)
        }
        .environmentObject(hub)
        .onReceive(NotificationCenter.default.publisher(for: .openStatsDay)) { note in
            guard let day = note.object as? Date else { return }
            hub.isOpen = false
            hub.todayOpen = false
            hub.tab = 1
            hub.statsDay = day
        }
        .onAppear {
            // Первый запуск ведёт мастер «Подключение по шагам» на вкладке «Тренировка» (раньше здесь же
            // открывалось меню «Датчик» — два окна одновременно мешали друг другу).
        }
    }

}

/// Значок состояния связи для панели навигации.
/// Через мост — две точки: «Мост» (связь телефона с мостом) и «Датчик» (связь моста с датчиком).
/// «Мост» зеленеет, как только телефон связался с мостом; датчик показывается отдельно.
struct StatusBadge: View {
    @EnvironmentObject var ble: BLEManager

    var body: some View {
        HStack(spacing: 6) {
            if bridgeLinked {
                if ble.bridgeAuthFailed {
                    dot(Theme.worst, "Мост: нужен пароль")
                } else {
                    dot(Theme.best, "Мост")
                    dot(sensorColor, "Датчик")
                }
            } else {
                dot(color, short)
            }
            if let b = ble.bridgeBattery {
                Image(systemName: batteryIcon(b))
                    .font(.caption)
                    .foregroundStyle(b.isLow ? Theme.worst : Theme.secondary)
                Text("\(b.percent)%")
                    .font(.caption.weight(.semibold).monospacedDigit())
                    .foregroundStyle(b.isLow ? Theme.worst : Theme.text)
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(Capsule().fill(Color(.secondarySystemBackground)))
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(spoken)
    }

    private func dot(_ color: Color, _ text: String) -> some View {
        HStack(spacing: 4) {
            Circle()
                .fill(color)
                .frame(width: 9, height: 9)
            Text(text)
                .font(.caption.weight(.semibold))
                .lineLimit(1)
        }
    }

    private func batteryIcon(_ b: BridgeBattery) -> String {
        if b.charging { return "battery.100.bolt" }
        switch b.percent {
        case 88...: return "battery.100"
        case 63..<88: return "battery.75"
        case 38..<63: return "battery.50"
        case 13..<38: return "battery.25"
        default: return "battery.0"
        }
    }

    /// Телефон связан с мостом (датчик у моста может быть и не подключён).
    private var bridgeLinked: Bool {
        guard ble.isBridge, case .ready = ble.status else { return false }
        return true
    }

    /// Датчик у моста: зелёный — на связи, красный — моста к датчику нет, серый — мост ещё не сообщил.
    private var sensorColor: Color {
        switch ble.bridgeState {
        case .connected: return Theme.best
        case .unknown: return .gray
        default: return Theme.worst
        }
    }

    /// Без моста (датчик напрямую, демо, подключение, нет связи) — одна точка.
    private var color: Color {
        switch ble.status {
        case .ready: return Theme.best
        case .demo: return Theme.wait
        case .connecting: return Theme.wait
        case .disconnected: return Theme.worst
        }
    }

    private var short: String {
        switch ble.status {
        case .ready(let n): return n
        case .demo: return "Демо"
        case .connecting: return "Подключение…"
        case .disconnected: return "Нет связи"
        }
    }

    /// То же словами — для VoiceOver: цвет точек он не произносит.
    private var spoken: String {
        guard bridgeLinked else { return short }
        if ble.bridgeAuthFailed { return "Мост: нужен пароль" }
        switch ble.bridgeState {
        case .connected: return "Мост на связи, датчик на связи"
        case .unknown: return "Мост на связи, состояние датчика уточняется"
        default: return "Мост на связи, датчик не подключён"
        }
    }
}

/// Звук и вибрация, когда пришёл результат с финиша (включаются в «?» → «Настройки» → «Звук и голос»).
enum FinishSignal {
    static func play() {
        let d = UserDefaults.standard
        if d.object(forKey: SettingKey.finishSound) as? Bool ?? true {
            AudioServicesPlaySystemSound(1052)   // короткий сигнал; в беззвучном режиме iPhone молчит
        }
        if d.object(forKey: SettingKey.finishVibration) as? Bool ?? true {
            AudioServicesPlaySystemSound(kSystemSoundID_Vibrate)   // сильная вибрация — слышно и в кармане
            Haptics.finish()   // и «успех» — отличается от двойного толчка на старте
        }
    }
}

/// Предупреждение «мост скоро разрядится» (по ответу «@bat»).
struct BridgeBatteryBanner: View {
    @EnvironmentObject var ble: BLEManager

    var body: some View {
        Group {
            if let b = ble.bridgeBattery, b.isLow {
                warning("Мост: заряд \(b.percent)% — пора заряжать")
            }
            // Аккумулятор датчика, к которому подключён мост (опрос в паузах, раз в 5 минут).
            if ble.sensorBatteryLow, let v = ble.sensorConfig?.battery {
                warning(String(format: "Датчик (%@): %.2f В — пора заряжать", ble.sensorConfig?.roleTitle ?? "подключённый", v))
            }
        }
    }

    private func warning(_ text: String) -> some View {
        Label(text, systemImage: "battery.25")
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(Theme.worst)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(12)
            .background(RoundedRectangle(cornerRadius: 14).fill(Theme.worst.opacity(0.12)))
    }
}

/// Предупреждение, когда мост подключён, а датчик — нет.
struct SensorUnavailableBanner: View {
    @EnvironmentObject var ble: BLEManager

    var body: some View {
        if let reason = ble.sensorUnavailableReason {
            Label(reason, systemImage: "exclamationmark.triangle.fill")
                .font(.footnote)
                .foregroundStyle(Theme.wait)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
    }
}

/// Строка «параметр + команда + кнопка отправки».
struct SendRow<Content: View>: View {
    @EnvironmentObject var ble: BLEManager
    let command: String
    /// Если задано — перед отправкой спросить подтверждение с этим текстом.
    var confirm: String? = nil
    @ViewBuilder var content: Content
    @State private var asking = false

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                content
                Text(command)
                    .font(.caption.monospaced())
                    .foregroundStyle(.secondary)
            }
            Spacer(minLength: 0)
            Button {
                if confirm != nil { asking = true } else { sendAndRefresh() }
            } label: {
                Image(systemName: "paperplane.fill")
                    .frame(width: 36, height: 36)
            }
            .buttonStyle(.bordered)
            .disabled(!ble.canSendToSensor)
            .accessibilityLabel("Отправить \(command)")
        }
        .alert("Отправить \(command)?", isPresented: $asking) {
            Button("Отправить", role: .destructive) { sendAndRefresh() }
            Button("Отмена", role: .cancel) {}
        } message: {
            Text(confirm ?? "")
        }
    }

    /// Отправить настройку и перечитать датчик, чтобы на экране было то, что он принял.
    private func sendAndRefresh() {
        ble.send(command)
        ble.requestSensorConfig(after: 1.2)
    }
}

/// Общие ключи настроек.
/// Оформление приложения: тёмное (как раньше), светлое, «Солнце и снег» (чёрное на белом) или как в системе iPhone.
enum Appearance: String, CaseIterable, Identifiable {
    case dark, light, snow, system
    var id: String { rawValue }
    var title: String {
        switch self {
        case .dark: return "Тёмная"
        case .light: return "Светлая"
        case .snow: return "Снег"
        case .system: return "Как в системе"
        }
    }
    /// Тема для всех окон приложения (и открытых листов).
    static func apply(_ a: Appearance) {
        let style: UIUserInterfaceStyle = a == .dark ? .dark : (a == .light || a == .snow) ? .light : .unspecified
        for scene in UIApplication.shared.connectedScenes {
            (scene as? UIWindowScene)?.windows.forEach { w in
                // «Светлая» ↔ «Снег»: стиль окна тот же, и цвета сами не перерисуются — на миг переключаем стиль.
                if w.overrideUserInterfaceStyle == style, style == .light {
                    w.overrideUserInterfaceStyle = .dark
                    DispatchQueue.main.async { w.overrideUserInterfaceStyle = style }
                } else {
                    w.overrideUserInterfaceStyle = style
                }
            }
        }
    }

    var colorScheme: ColorScheme? {
        switch self {
        case .dark: return .dark
        case .light, .snow: return .light
        case .system: return nil
        }
    }
}

enum SettingKey {
    /// Вкладка «Сегодня»: тренировка или соревнование.
    static let todayKind = "s.todayKind"
    static let appearance = "s.appearance"
    static let phonePlace = "s.phonePlace"
    static let finishVideo = "s.finishVideo"
    static let liveActivity = "s.liveActivity"
    static let voice = "s.voice"
    static let voiceCall = "s.voiceCall"
    static let intervalBeeps = "s.intervalBeeps"
    static let group = "s.group"
    static let sensorNum = "s.sensorNum"
    static let sensorTotal = "s.sensorTotal"
    static let board = "s.board"
    static let mode = "s.mode"
    static let raceVariant = "race.variant"
    static let segments = "s.segments"
    static let auto = "s.auto"
    static let splits = "s.splits"
    static let displayTime = "s.displayTime"
    static let width = "s.width"
    static let sensor = "s.sensor"
    static let athlete = "s.athlete"
    static let lidar = "s.lidar"
    static let autoIncrement = "r.autoIncrement"
    static let finishSound = "r.finishSound"
    static let finishVibration = "r.finishVibration"
    static let metric = "r.metric"
    static let distance = "r.distance"
    static let order = "r.order"
    static let nextBib = "race.nextBib"
}

/// «Идёт тренировка»: телефон подключился к мосту, где уже работает другой телефон (оператор).
/// Две плашки: смотреть текущую тренировку (с выбором роли) или начать новую — запросом роли оператора.
/// Просмотр открывается внутри этого же окна.
struct JoinTrainingSheet: View {
    /// Адрес тренировки ведущего телефона приходит от моста, иногда позже, чем открылось это окно.
    @ObservedObject var ble: BLEManager
    let onRole: (SessionRole) -> Void
    let onNew: () -> Void
    @Environment(\.dismiss) private var dismiss
    @State private var watchURL: URL?
    @State private var asFinish = false
    @State private var boardURL: URL?
    /// Роль выбрана, а адреса тренировки ещё нет — ждём его, а не закрываем окно молча
    /// (05.12.2026: iPad в роли «на финише» оставался на своём экране, правки уходили в его протокол).
    @State private var waiting = false

    private var shared: URL? { ble.sharedTraining }

    var body: some View {
        if let watchURL {
            // «На финише» — с видео финиша и правками; остальные роли — просмотр и табло.
            CoachSessionWatchView(urls: [watchURL], finish: asFinish)
        } else if waiting {
            NavigationStack {
                VStack(spacing: 14) {
                    ProgressView()
                    Text("Жду ведущий телефон…").font(.headline)
                    Text("Как только он сообщит адрес тренировки, здесь откроется, кто на трассе и результаты. Ведущий телефон должен быть в сети моста «SplitTimeSBL», приложение на нём — открыто.")
                        .font(.footnote).foregroundStyle(Theme.secondary).multilineTextAlignment(.center)
                }
                .padding()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Theme.background.ignoresSafeArea())
                .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } } }
            }
            .onAppear { if let shared { watchURL = shared } }
            .onChange(of: ble.sharedTraining) { url in if let url { watchURL = url } }
        } else {
            offer
        }
    }

    private var offer: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 14) {
                    Text("На мосту уже идёт тренировка — ею управляет другой телефон.")
                        .foregroundStyle(Theme.secondary)
                        .frame(maxWidth: .infinity, alignment: .leading)
                    VStack(alignment: .leading, spacing: 10) {
                        Label("Смотреть текущую тренировку", systemImage: "eye").font(.headline)
                        Text(shared == nil
                             ? "Кто на трассе и результаты появятся, когда телефон оператора обновит приложение. Выберите, где вы:"
                             : "Сразу откроется, что происходит: кто на трассе и результаты. Выберите, где вы:")
                            .font(.footnote).foregroundStyle(Theme.secondary)
                        ForEach(SessionRole.allCases) { role in
                            Button {
                                onRole(role)
                                asFinish = role == .finish
                                if let shared { watchURL = shared } else { waiting = true }
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(role == .watch ? "Наблюдатель" : role.title).font(.body.weight(.semibold))
                                    Text(role.hint).font(.caption).foregroundStyle(Theme.secondary)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(12)
                                .background(RoundedRectangle(cornerRadius: 12).fill(Theme.background))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(14)
                    .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))

                    if let shared {
                        // Табло на весь экран: результаты текущей тренировки, обновляются сами (наблюдатель).
                        Button {
                            onRole(.watch)
                            boardURL = shared
                        } label: {
                            VStack(alignment: .leading, spacing: 6) {
                                Label("Табло", systemImage: "rectangle.on.rectangle").font(.headline)
                                Text("Крупно на весь экран: последний финиш, место и время, ниже — лучшие результаты.")
                                    .font(.footnote).foregroundStyle(Theme.secondary)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14)
                            .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
                        }
                        .buttonStyle(.plain)
                    }

                    Button {
                        onNew()
                        dismiss()
                    } label: {
                        VStack(alignment: .leading, spacing: 6) {
                            Label("Новая тренировка", systemImage: "flag.checkered").font(.headline)
                            Text("Запросить роль оператора: нынешний оператор должен подтвердить на своём телефоне (до 30 секунд).")
                                .font(.footnote).foregroundStyle(Theme.secondary)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(14)
                        .background(RoundedRectangle(cornerRadius: 14).fill(Theme.card))
                    }
                    .buttonStyle(.plain)
                }
                .padding()
            }
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Идёт тренировка")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Закрыть") { dismiss() } } }
            .fullScreenCover(item: Binding(get: { boardURL.map { WatchLink(url: $0) } }, set: { boardURL = $0?.url })) { link in
                RemoteBoardView(url: link.url)
            }
        }
    }
}

/// Табло текущей тренировки на весь экран: результаты стартового телефона, сами обновляются раз в 2 с.
struct RemoteBoardView: View {
    @StateObject private var viewer: CoachSessionViewer
    init(url: URL) { _viewer = StateObject(wrappedValue: CoachSessionViewer(urls: [url], interval: 2)) }
    var body: some View {
        FullScreenBoard(remote: viewer.payload?.results ?? [])
            .onAppear { viewer.start() }
            .onDisappear { viewer.stop() }
    }
}

struct WatchLink: Identifiable { let url: URL; var id: String { url.absoluteString } }

/// Статистика текущей тренировки онлайн: результаты стартового телефона, обновляются раз в 3 с.
/// Общая, по спортсменам, «Сравнить» с выбранными — как у ведущего.
struct RemoteStatsView: View {
    @StateObject private var viewer: CoachSessionViewer
    init(urls: [URL]) { _viewer = StateObject(wrappedValue: CoachSessionViewer(urls: urls, interval: 3)) }
    var body: some View {
        StatsView(remote: viewer.payload?.results ?? [])
            .onAppear { viewer.start() }
            .onDisappear { viewer.stop() }
    }
}
