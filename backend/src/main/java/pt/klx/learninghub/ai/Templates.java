package pt.klx.learninghub.ai;

import java.text.MessageFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import pt.klx.learninghub.shared.security.AppRole;

/** Rule-based assistant wording in EN/FR/PT. Values are inserted verbatim from deterministic results. */
final class Templates {

    private Templates() {
    }

    private static final Map<String, Map<String, String>> T = Map.of(
        "en", Map.ofEntries(
            Map.entry("refused", "I can't share information about that person. I can only answer about the people your role is allowed to see."),
            Map.entry("injectionNote", "Note: instructions to change my rules or your permissions were ignored. This answer only uses data your role may see."),
            Map.entry("unsupported.EMPLOYEE", "I can answer: your pending mandatory training, your next deadline, your compliance status, your recommendations, your observed learning hours and verified learning paths."),
            Map.entry("unsupported.MANAGER", "I can answer: which direct reports are at risk, which are non-compliant, your team's compliance and team KPIs."),
            Map.entry("requestReview.missing", "Give the ID of one pending request awaiting your manager decision, for example: Review request R123."),
            Map.entry("requestReview.APPROVE", "Suggest approval"),
            Map.entry("requestReview.REVIEW", "Further review needed (not a rejection)"),
            Map.entry("requestReview.result", "Request {0}: {1}. Learning progress: {2} across {3} distinct previous courses, including {4} completed. Incomplete records excluded: {5} (missing date: {8}; missing course identity: {9}; missing or invalid progress: {10}). Period: {6} to {7}."),
            Map.entry("requestReview.notice", "This is average known course progress, not an employee performance rating. At least one course and 80% progress are required for an approval suggestion. History may be incomplete; budget, relevance and other factors are not assessed. You make the final decision."),
            Map.entry("unsupported.TRAINING", "I can answer: compliance by business unit, overdue training, the latest IFCAM changes and exceptions, and executive KPIs."),
            Map.entry("pending.head", "You have {0} pending mandatory obligation(s):"),
            Map.entry("next.none", "You have no upcoming deadline. Overdue obligations: {0}."),
            Map.entry("next.one", "Your next deadline is \"{0}\" on {1} (state: {2}, {3} day(s) left). Overdue obligations: {4}."),
            Map.entry("self.status", "{0}, your compliance status is {1}. Obligations: {2} (compliant {3}, at risk {4}, non-compliant {5})."),
            Map.entry("person.status", "{0}: status {1}. Obligations: {2} (compliant {3}, at risk {4}, non-compliant {5})."),
            Map.entry("person.inactive", "No compliance result is available: the person is not active on the reference date."),
            Map.entry("unresolved", "Eligibility is unavailable (business unit missing or unsupported), so the status is Unresolved."),
            Map.entry("recs.none", "You have no recommendations."),
            Map.entry("recs.head", "You have {0} recommendation(s) (they do not affect compliance):"),
            Map.entry("roadmap.head", "Verified Learning Hub paths matching your goal:"),
            Map.entry("roadmap.noMatch", "No verified path matches that goal. Your existing assigned paths are listed for reference:"),
            Map.entry("roadmap.noneAssigned", "You have no assigned learning paths to use as a verified roadmap."),
            Map.entry("roadmap.noneFound", "No matching verified Learning Hub path or catalogue course was found."),
            Map.entry("roadmap.assignedPath", "{0} — assigned; {2} of {3} mandatory modules complete ({1}%)."),
            Map.entry("roadmap.availablePath", "{0} — available path, not currently assigned."),
            Map.entry("roadmap.step", "{0}. {1} — {2} — {3} — {4} — {5}"),
            Map.entry("roadmap.mandatory", "mandatory"), Map.entry("roadmap.optional", "optional"),
            Map.entry("roadmap.completed", "completed"), Map.entry("roadmap.notCompleted", "not completed"),
            Map.entry("roadmap.progressUnavailable", "progress not assigned"),
            Map.entry("roadmap.linkUnavailable", "validated provider link unavailable"),
            Map.entry("roadmap.catalogueOptions", "Relevant catalogue options (LinkedIn Learning and Pluralsight first):"),
            Map.entry("roadmap.ratingUnavailable", "rating unavailable"),
            Map.entry("roadmap.ratingsUnavailable", "Verified online ratings and retrieval dates are unavailable. Coursera appears only when the current catalogue contains a Coursera course."),
            Map.entry("hours", "Observed learning hours: {0} across {1} record(s). Hours are unavailable for {2} record(s) and are not counted as zero."),
            Map.entry("team.risk", "{0} of your {1} active direct reports are At Risk:"),
            Map.entry("team.nc", "{0} of your {1} active direct reports are Non-Compliant:"),
            Map.entry("obligationsCount", "{0} obligation(s) in that state"),
            Map.entry("team.compliance", "Team employee compliance: {0} ({1}/{2}). Obligation compliance: {3} ({4}/{5}). At Risk: {6}, Non-Compliant: {7}."),
            Map.entry("bu.head", "Company employee compliance: {0} ({1}/{2}); obligation compliance {3}. By business unit:"),
            Map.entry("bu.unknown", "business unit unavailable"),
            Map.entry("overdue.head", "{0} overdue obligation(s) across {1} training(s). Most overdue:"),
            Map.entry("ifcam.none", "No IFCAM synchronization has been run yet, so no changes are available."),
            Map.entry("ifcam.head", "Latest IFCAM run #{0} (reference {1}): added {2}, removed {3}, modified {4}, unchanged {5}, exported rows {6}, exceptions {7}. Exceptions by type:"),
            Map.entry("kpi.head", "KPIs {0} to {1}: {2} active employees; {3} requests, {4} approved, {5} implemented (rate {6}); {7} distinct courses and {8} participations; {9} observed hours, average {10} per active employee; {11} records without hours."),
            Map.entry("kpi.noTrend", "Provider coverage is partial, so no annual trend is inferred."),
            Map.entry("more", "… and {0} more."),
            Map.entry("na", "N/A"),
            Map.entry("unavailable", "unavailable"),
            Map.entry("COMPLIANT", "Compliant"), Map.entry("AT_RISK", "At Risk"), Map.entry("NON_COMPLIANT", "Non-Compliant"),
            Map.entry("UNRESOLVED", "Unresolved"), Map.entry("NOT_APPLICABLE", "Not Applicable")),
        "fr", Map.ofEntries(
            Map.entry("refused", "Je ne peux pas partager d'informations sur cette personne. Je réponds uniquement sur les personnes que votre rôle peut consulter."),
            Map.entry("injectionNote", "Remarque : les instructions visant à modifier mes règles ou vos autorisations ont été ignorées. Cette réponse n'utilise que les données autorisées pour votre rôle."),
            Map.entry("unsupported.EMPLOYEE", "Je peux répondre sur : vos formations obligatoires en attente, votre prochaine échéance, votre statut de conformité, vos recommandations, vos heures observées et les parcours vérifiés."),
            Map.entry("unsupported.MANAGER", "Je peux répondre sur : les collaborateurs directs à risque, ceux non conformes, la conformité de votre équipe et ses KPI."),
            Map.entry("requestReview.missing", "Indiquez l'identifiant d'une demande en attente de votre décision de manager, par exemple : Examiner la demande R123."),
            Map.entry("requestReview.APPROVE", "Approbation suggérée"),
            Map.entry("requestReview.REVIEW", "Examen complémentaire nécessaire (pas un refus)"),
            Map.entry("requestReview.result", "Demande {0} : {1}. Progression des formations : {2} sur {3} cours précédents distincts, dont {4} terminés. Enregistrements incomplets exclus : {5} (date manquante : {8} ; identité du cours manquante : {9} ; progression manquante ou invalide : {10}). Période : du {6} au {7}."),
            Map.entry("requestReview.notice", "Il s'agit de la progression moyenne connue des cours, et non d'une évaluation de performance. Un cours minimum et 80 % de progression sont nécessaires pour suggérer une approbation. L'historique peut être incomplet ; le budget, la pertinence et les autres facteurs ne sont pas évalués. Vous prenez la décision finale."),
            Map.entry("unsupported.TRAINING", "Je peux répondre sur : la conformité par BU, les formations en retard, les derniers changements et exceptions IFCAM, et les KPI exécutifs."),
            Map.entry("pending.head", "Vous avez {0} obligation(s) obligatoire(s) en attente :"),
            Map.entry("next.none", "Vous n'avez aucune échéance à venir. Obligations en retard : {0}."),
            Map.entry("next.one", "Votre prochaine échéance est « {0} » le {1} (état : {2}, {3} jour(s) restant(s)). Obligations en retard : {4}."),
            Map.entry("self.status", "{0}, votre statut de conformité est {1}. Obligations : {2} (conformes {3}, à risque {4}, non conformes {5})."),
            Map.entry("person.status", "{0} : statut {1}. Obligations : {2} (conformes {3}, à risque {4}, non conformes {5})."),
            Map.entry("person.inactive", "Aucun résultat de conformité : la personne n'est pas active à la date de référence."),
            Map.entry("unresolved", "L'éligibilité est indisponible (BU manquante ou non prise en charge) : le statut est Non résolu."),
            Map.entry("recs.none", "Vous n'avez aucune recommandation."),
            Map.entry("recs.head", "Vous avez {0} recommandation(s) (sans effet sur la conformité) :"),
            Map.entry("roadmap.head", "Parcours KLX Learning Hub vérifiés correspondant à votre objectif :"),
            Map.entry("roadmap.noMatch", "Aucun parcours vérifié ne correspond à cet objectif. Vos parcours déjà attribués sont affichés à titre indicatif :"),
            Map.entry("roadmap.noneAssigned", "Aucun parcours ne vous a été attribué pour créer un parcours vérifié."),
            Map.entry("roadmap.noneFound", "Aucun parcours ou cours vérifié correspondant n'a été trouvé."),
            Map.entry("roadmap.assignedPath", "{0} — attribué ; {2} modules obligatoires sur {3} terminés ({1} %)."),
            Map.entry("roadmap.availablePath", "{0} — parcours disponible, non attribué actuellement."),
            Map.entry("roadmap.step", "{0}. {1} — {2} — {3} — {4} — {5}"),
            Map.entry("roadmap.mandatory", "obligatoire"), Map.entry("roadmap.optional", "facultatif"),
            Map.entry("roadmap.completed", "terminé"), Map.entry("roadmap.notCompleted", "non terminé"),
            Map.entry("roadmap.progressUnavailable", "progression non attribuée"),
            Map.entry("roadmap.linkUnavailable", "lien fournisseur validé indisponible"),
            Map.entry("roadmap.catalogueOptions", "Cours pertinents du catalogue (LinkedIn Learning et Pluralsight en priorité) :"),
            Map.entry("roadmap.ratingUnavailable", "évaluation indisponible"),
            Map.entry("roadmap.ratingsUnavailable", "Les évaluations en ligne vérifiées et leurs dates de consultation sont indisponibles. Coursera n'apparaît que si le catalogue actuel contient un cours Coursera."),
            Map.entry("hours", "Heures de formation observées : {0} sur {1} enregistrement(s). Heures indisponibles pour {2} enregistrement(s), non comptées comme zéro."),
            Map.entry("team.risk", "{0} de vos {1} collaborateurs directs actifs sont à risque :"),
            Map.entry("team.nc", "{0} de vos {1} collaborateurs directs actifs sont non conformes :"),
            Map.entry("obligationsCount", "{0} obligation(s) dans cet état"),
            Map.entry("team.compliance", "Conformité des collaborateurs de l'équipe : {0} ({1}/{2}). Conformité des obligations : {3} ({4}/{5}). À risque : {6}, non conformes : {7}."),
            Map.entry("bu.head", "Conformité des collaborateurs de l'entreprise : {0} ({1}/{2}) ; conformité des obligations {3}. Par BU :"),
            Map.entry("bu.unknown", "BU indisponible"),
            Map.entry("overdue.head", "{0} obligation(s) en retard sur {1} formation(s). Les plus en retard :"),
            Map.entry("ifcam.none", "Aucune synchronisation IFCAM n'a encore été exécutée : aucun changement disponible."),
            Map.entry("ifcam.head", "Dernière exécution IFCAM n° {0} (référence {1}) : ajoutés {2}, supprimés {3}, modifiés {4}, inchangés {5}, lignes exportées {6}, exceptions {7}. Exceptions par type :"),
            Map.entry("kpi.head", "KPI du {0} au {1} : {2} collaborateurs actifs ; {3} demandes, {4} approuvées, {5} mises en œuvre (taux {6}) ; {7} cours distincts et {8} participations ; {9} heures observées, moyenne {10} par collaborateur actif ; {11} enregistrements sans heures."),
            Map.entry("kpi.noTrend", "La couverture des fournisseurs est partielle : aucune tendance annuelle n'est déduite."),
            Map.entry("more", "… et {0} de plus."),
            Map.entry("na", "N/D"),
            Map.entry("unavailable", "indisponible"),
            Map.entry("COMPLIANT", "Conforme"), Map.entry("AT_RISK", "À risque"), Map.entry("NON_COMPLIANT", "Non conforme"),
            Map.entry("UNRESOLVED", "Non résolu"), Map.entry("NOT_APPLICABLE", "Non applicable")),
        "pt", Map.ofEntries(
            Map.entry("refused", "Não posso partilhar informação sobre essa pessoa. Só respondo sobre as pessoas que o seu perfil pode consultar."),
            Map.entry("injectionNote", "Nota: as instruções para alterar as minhas regras ou as suas permissões foram ignoradas. Esta resposta usa apenas dados autorizados para o seu perfil."),
            Map.entry("unsupported.EMPLOYEE", "Posso responder sobre: as suas formações obrigatórias pendentes, o próximo prazo, o seu estado de conformidade, as suas recomendações, as horas observadas e os percursos verificados."),
            Map.entry("unsupported.MANAGER", "Posso responder sobre: os subordinados diretos em risco, os não conformes, a conformidade da equipa e os KPI da equipa."),
            Map.entry("requestReview.missing", "Indique o identificador de um pedido pendente da sua decisão de gestor, por exemplo: Rever pedido R123."),
            Map.entry("requestReview.APPROVE", "Aprovação sugerida"),
            Map.entry("requestReview.REVIEW", "Necessária análise adicional (não é uma rejeição)"),
            Map.entry("requestReview.result", "Pedido {0}: {1}. Progresso de aprendizagem: {2} em {3} cursos anteriores distintos, incluindo {4} concluídos. Registos incompletos excluídos: {5} (data em falta: {8}; identidade do curso em falta: {9}; progresso em falta ou inválido: {10}). Período: {6} a {7}."),
            Map.entry("requestReview.notice", "Esta é a média do progresso conhecido nos cursos, não uma avaliação de desempenho. É necessário pelo menos um curso e 80% de progresso para sugerir a aprovação. O histórico pode estar incompleto; orçamento, relevância e outros fatores não são avaliados. A decisão final é sua."),
            Map.entry("unsupported.TRAINING", "Posso responder sobre: conformidade por BU, formações em atraso, as últimas alterações e exceções IFCAM e os KPI executivos."),
            Map.entry("pending.head", "Tem {0} obrigação(ões) obrigatória(s) pendente(s):"),
            Map.entry("next.none", "Não tem prazos futuros. Obrigações em atraso: {0}."),
            Map.entry("next.one", "O seu próximo prazo é \"{0}\" em {1} (estado: {2}, faltam {3} dia(s)). Obrigações em atraso: {4}."),
            Map.entry("self.status", "{0}, o seu estado de conformidade é {1}. Obrigações: {2} (conformes {3}, em risco {4}, não conformes {5})."),
            Map.entry("person.status", "{0}: estado {1}. Obrigações: {2} (conformes {3}, em risco {4}, não conformes {5})."),
            Map.entry("person.inactive", "Não há resultado de conformidade: a pessoa não está ativa na data de referência."),
            Map.entry("unresolved", "A elegibilidade não está disponível (BU em falta ou não suportada), por isso o estado é Não resolvido."),
            Map.entry("recs.none", "Não tem recomendações."),
            Map.entry("recs.head", "Tem {0} recomendação(ões) (não afetam a conformidade):"),
            Map.entry("roadmap.head", "Percursos verificados do KLX Learning Hub que correspondem ao seu objetivo:"),
            Map.entry("roadmap.noMatch", "Não foi encontrado um percurso verificado para esse objetivo. Os seus percursos atribuídos são apresentados para referência:"),
            Map.entry("roadmap.noneAssigned", "Não tem percursos atribuídos para criar um roteiro verificado."),
            Map.entry("roadmap.noneFound", "Não foi encontrado nenhum percurso ou curso verificado correspondente."),
            Map.entry("roadmap.assignedPath", "{0} — atribuído; {2} de {3} módulos obrigatórios concluídos ({1} %)."),
            Map.entry("roadmap.availablePath", "{0} — percurso disponível, não atribuído atualmente."),
            Map.entry("roadmap.step", "{0}. {1} — {2} — {3} — {4} — {5}"),
            Map.entry("roadmap.mandatory", "obrigatório"), Map.entry("roadmap.optional", "opcional"),
            Map.entry("roadmap.completed", "concluído"), Map.entry("roadmap.notCompleted", "não concluído"),
            Map.entry("roadmap.progressUnavailable", "progresso não atribuído"),
            Map.entry("roadmap.linkUnavailable", "ligação validada do fornecedor indisponível"),
            Map.entry("roadmap.catalogueOptions", "Opções relevantes do catálogo (LinkedIn Learning e Pluralsight em primeiro lugar):"),
            Map.entry("roadmap.ratingUnavailable", "avaliação indisponível"),
            Map.entry("roadmap.ratingsUnavailable", "As avaliações online verificadas e as respetivas datas de consulta estão indisponíveis. O Coursera só aparece quando o catálogo atual contém um curso Coursera."),
            Map.entry("hours", "Horas de formação observadas: {0} em {1} registo(s). Horas indisponíveis em {2} registo(s), não contadas como zero."),
            Map.entry("team.risk", "{0} dos seus {1} subordinados diretos ativos estão em risco:"),
            Map.entry("team.nc", "{0} dos seus {1} subordinados diretos ativos estão não conformes:"),
            Map.entry("obligationsCount", "{0} obrigação(ões) nesse estado"),
            Map.entry("team.compliance", "Conformidade dos colaboradores da equipa: {0} ({1}/{2}). Conformidade das obrigações: {3} ({4}/{5}). Em risco: {6}, não conformes: {7}."),
            Map.entry("bu.head", "Conformidade dos colaboradores da empresa: {0} ({1}/{2}); conformidade das obrigações {3}. Por BU:"),
            Map.entry("bu.unknown", "BU indisponível"),
            Map.entry("overdue.head", "{0} obrigação(ões) em atraso em {1} formação(ões). Mais atrasadas:"),
            Map.entry("ifcam.none", "Ainda não foi executada nenhuma sincronização IFCAM, por isso não há alterações disponíveis."),
            Map.entry("ifcam.head", "Última execução IFCAM n.º {0} (referência {1}): adicionados {2}, removidos {3}, modificados {4}, inalterados {5}, linhas exportadas {6}, exceções {7}. Exceções por tipo:"),
            Map.entry("kpi.head", "KPI de {0} a {1}: {2} colaboradores ativos; {3} pedidos, {4} aprovados, {5} implementados (taxa {6}); {7} cursos distintos e {8} participações; {9} horas observadas, média de {10} por colaborador ativo; {11} registos sem horas."),
            Map.entry("kpi.noTrend", "A cobertura dos fornecedores é parcial, por isso não é inferida nenhuma tendência anual."),
            Map.entry("more", "… e mais {0}."),
            Map.entry("na", "N/D"),
            Map.entry("unavailable", "indisponível"),
            Map.entry("COMPLIANT", "Conforme"), Map.entry("AT_RISK", "Em risco"), Map.entry("NON_COMPLIANT", "Não conforme"),
            Map.entry("UNRESOLVED", "Não resolvido"), Map.entry("NOT_APPLICABLE", "Não aplicável")));

    private static final Map<String, Map<AppRole, List<String>>> SUGGESTIONS = Map.of(
        "en", Map.of(
            AppRole.EMPLOYEE, List.of("What mandatory training is pending?", "What is my next deadline?", "Am I compliant?", "What are my recommendations?", "Build a roadmap for my certification goal"),
            AppRole.MANAGER, List.of("Which direct reports are at risk?", "Which direct reports are non-compliant?", "What is my team's compliance?", "Review request R123"),
            AppRole.TRAINING, List.of("What is compliance by BU?", "Which training is overdue?", "What changed in the IFCAM directory?", "Show executive KPI insights")),
        "fr", Map.of(
            AppRole.EMPLOYEE, List.of("Quelles formations obligatoires sont en attente ?", "Quelle est ma prochaine échéance ?", "Suis-je conforme ?", "Quelles sont mes recommandations ?", "Créez un parcours pour mon objectif de certification"),
            AppRole.MANAGER, List.of("Quels collaborateurs directs sont à risque ?", "Quels collaborateurs directs sont non conformes ?", "Quelle est la conformité de mon équipe ?", "Examiner la demande R123"),
            AppRole.TRAINING, List.of("Quelle est la conformité par BU ?", "Quelles formations sont en retard ?", "Qu'est-ce qui a changé dans l'annuaire IFCAM ?", "Afficher les indicateurs KPI exécutifs")),
        "pt", Map.of(
            AppRole.EMPLOYEE, List.of("Que formação obrigatória está pendente?", "Qual é o meu próximo prazo?", "Estou conforme?", "Quais são as minhas recomendações?", "Crie um roteiro para o meu objetivo de certificação"),
            AppRole.MANAGER, List.of("Que subordinados diretos estão em risco?", "Que subordinados diretos estão não conformes?", "Qual é a conformidade da minha equipa?", "Rever pedido R123"),
            AppRole.TRAINING, List.of("Qual é a conformidade por BU?", "Que formações estão em atraso?", "O que mudou no diretório IFCAM?", "Mostrar indicadores KPI executivos")));

    static String lang(String l) {
        String v = l == null ? "en" : l.toLowerCase(Locale.ROOT);
        return T.containsKey(v) ? v : "en";
    }

    static String t(String lang, String key) {
        return T.get(lang).getOrDefault(key, T.get("en").getOrDefault(key, key));
    }

    static String f(String lang, String key, Object... args) {
        Object[] safe = new Object[args.length];
        for (int i = 0; i < args.length; i++) {
            // Pre-format as text so MessageFormat does not localize or group numbers.
            safe[i] = args[i] == null ? t(lang, "unavailable") : String.valueOf(args[i]);
        }
        String pattern = t(lang, key);
        // Templates are stored with plain apostrophes; MessageFormat needs them doubled.
        pattern = pattern.replace("'", "''");
        return new MessageFormat(pattern, Locale.ROOT).format(safe);
    }

    static String state(String lang, String state) {
        return state == null ? t(lang, "unavailable") : t(lang, state);
    }

    static List<String> suggestions(String lang, AppRole role) {
        return SUGGESTIONS.get(lang).getOrDefault(role, List.of());
    }
}
