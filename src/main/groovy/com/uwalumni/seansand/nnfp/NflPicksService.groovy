package com.uwalumni.seansand.nnfp

import java.util.regex.Pattern

class NflPicksService {

    RequestModel loadNflPicks() {
        RequestModel request = new RequestModel()
        request.title = 'NFL Picks'

        List<String> output = []
        NflOdds.getOdds(output)

        List<String> ordered = new ArrayList<>(Collections.nCopies(output.size(), (String) null))
        Pattern digit = Pattern.compile('\\d+')
        output.each { String line ->
            def matcher = digit.matcher(line)
            if (matcher.find()) {
                int index = Integer.parseInt(matcher.group(0)) - 1
                if (index >= 0 && index < ordered.size()) {
                    ordered[index] = line
                }
            }
        }

        ordered = ordered.reverse()
        output.add('')
        output.add('------')
        output.add('')
        ordered.each { output.add(it) }

        request.picks = output
        return request
    }
}
